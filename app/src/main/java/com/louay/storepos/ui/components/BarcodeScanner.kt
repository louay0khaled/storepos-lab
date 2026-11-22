package com.louay.storepos.ui.components

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.Result
import com.google.zxing.ResultPoint
import com.journeyapps.barcodescanner.BarcodeCallback
import com.journeyapps.barcodescanner.BarcodeResult
import com.journeyapps.barcodescanner.DecoratedBarcodeView
import com.journeyapps.barcodescanner.Decoder
import com.journeyapps.barcodescanner.DecoderFactory
import java.util.EnumMap

/**
 * Continuous-mode acceptance gate: while the same code stays in the frame,
 * ZXing re-decodes it several times per second; an identical code is accepted
 * at most once per this window (then it counts as a genuinely new unit).
 * A different code always resets the gate and is accepted immediately.
 */
private const val SAME_CODE_WINDOW_MS = 2500L

/**
 * Orientation-proof decoder (dev.6): ZXing decodes a frame in the
 * orientation the camera delivered it, so a product held sideways or
 * upside-down (barcode bars running vertically in the frame, or a 1D
 * code rotated 180° in-plane) never decoded — the owner's tea-box
 * photo. The library compensates for the PHONE's rotation, not the
 * PRODUCT's. This decoder keeps the stock pass first (0°, every call,
 * so the common upright case costs exactly what it cost before) and,
 * only on a miss, retries the SAME frame at one rotated orientation:
 * the preview source is a PlanarYUVLuminanceSource, whose
 * rotateCounterClockwise() performs the byte-array rotation with the
 * width/height swap inside ZXing core. The extra orientation cycles
 * 90° → 180° → 270° across successive calls (and sticks to whichever
 * one last succeeded, since a held product keeps its tilt), so a
 * rotated code is caught within a few frames while the per-frame cost
 * stays bounded at two decode passes — the decoder thread simply
 * processes the next preview frame after each call, as before.
 * TRY_HARDER (set by the factory) additionally makes the 1D readers
 * scan more rows in both directions, covering the marginal cases.
 *
 * Threading: the instance lives only on the library's single decoder
 * thread (created by the factory when decoding starts), so the plain
 * counters below need no synchronization.
 */
private class RotationTolerantDecoder(
    hints: Map<DecodeHintType, *>
) : Decoder(MultiFormatReader().apply { setHints(hints) }) {
    // journeyapps' Decoder wraps a Reader — the hints live ON the
    // reader (setHints), exactly as the library's own
    // DefaultDecoderFactory constructs it. (dev.6 first CI run failed
    // here: Decoder(hints) does not exist in the embedded library.)

    /** CCW quarter-turns (1..3) the next fallback attempt will use. */
    private var attemptCursor = 1

    /** CCW quarter-turns that last produced a hit; 0 = none yet. */
    private var lastGoodTurns = 0

    override fun decode(source: LuminanceSource): Result? {
        // 0° first, every call — the upright fast path is unchanged.
        super.decode(source)?.let { return it }
        if (!source.isRotateSupported) return null
        val turns = if (lastGoodTurns in 1..3) lastGoodTurns else attemptCursor
        var rotated = source
        repeat(turns) { rotated = rotated.rotateCounterClockwise() }
        val result = super.decode(rotated)
        if (result != null) {
            lastGoodTurns = turns
        } else {
            // A sticky orientation that stopped hitting (the product
            // moved) is released, and the cycle advances either way.
            if (turns == lastGoodTurns) lastGoodTurns = 0
            attemptCursor = turns % 3 + 1
        }
        return result
    }
}

/**
 * Builds [RotationTolerantDecoder]s with the stock behavior preserved:
 * no POSSIBLE_FORMATS restriction (MultiFormatReader tries every
 * format, exactly like the default factory the app shipped with) and
 * TRY_HARDER added. Base hints handed in by the view are merged first,
 * mirroring DefaultDecoderFactory's merge order.
 */
private class RotationTolerantDecoderFactory : DecoderFactory {
    override fun createDecoder(baseHints: Map<DecodeHintType, *>): Decoder {
        val hints = EnumMap<DecodeHintType, Any>(DecodeHintType::class.java)
        hints.putAll(baseHints)
        hints[DecodeHintType.TRY_HARDER] = true
        return RotationTolerantDecoder(hints)
    }
}

/**
 * Full-screen barcode scanner (ZXing embedded, fully offline).
 * Single mode ([continuous] = false): the first decoded code is delivered and the
 * dialog closes itself. Continuous mode: codes keep flowing to [onCode] until the
 * user closes the dialog, but pass the acceptance gate in [ScannerView] — a code
 * identical to the last accepted one is swallowed entirely (no delivery, hence
 * no cart add / beep / toast in the caller) until [SAME_CODE_WINDOW_MS] have
 * passed; [feedback] (e.g. last added product + its cart quantity) is shown
 * under the viewfinder. The camera runtime permission is requested here, in
 * Arabic, the first time any entry point opens the scanner.
 */
@Composable
fun BarcodeScannerDialog(
    continuous: Boolean,
    feedback: String? = null,
    onCode: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sounds = LocalSoundEffects.current
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { result -> granted = result }
    LaunchedEffect(Unit) {
        if (!granted) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    // The ONE acceptance path (1.5 A2): a decoded scan and a manually
    // typed code land here identically — beep, deliver, and (in single
    // mode) close.
    val accept: (String) -> Unit = { code ->
        // v1.10: the accepted decode beeps here — the single choke
        // point both modes share (deduplicated upstream in continuous).
        sounds(com.louay.storepos.util.SoundEvent.SCAN)
        onCode(code)
        if (!continuous) onDismiss()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "إغلاق الماسح")
                    }
                    Text(
                        if (continuous) "مسح مستمر" else "مسح الباركود",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (!granted) {
                    Column(
                        Modifier.weight(1f).padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            Icons.Filled.PhotoCamera, contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "نحتاج إذن الكاميرا لمسح الباركود",
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Spacer(Modifier.height(16.dp))
                        GradientButton(
                            text = "منح إذن الكاميرا",
                            icon = Icons.Filled.PhotoCamera,
                            onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        TextButton(onClick = onDismiss) { Text("إلغاء") }
                    }
                } else {
                    // Torch state (1.5 A2): dim shops and power cuts are
                    // a daily case here, not an edge case.
                    var torchOn by remember { mutableStateOf(false) }
                    Box(Modifier.weight(1f)) {
                        ScannerView(
                            continuous = continuous,
                            torchOn = torchOn,
                            onBarcode = accept
                        )
                        IconButton(
                            onClick = { torchOn = !torchOn },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp)
                        ) {
                            Icon(
                                if (torchOn) Icons.Filled.FlashlightOn
                                else Icons.Filled.FlashlightOff,
                                contentDescription = if (torchOn) "إطفاء الكشاف" else "تشغيل الكشاف",
                                tint = if (torchOn) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Text(
                        feedback ?: "وجّه الكاميرا نحو باركود المنتج",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (feedback != null) FontWeight.Bold else FontWeight.Normal,
                        color = if (feedback != null) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(16.dp)
                    )
                }
                // Manual entry (1.5 A2): always available under the
                // viewfinder — a damaged barcode (or a denied camera)
                // must not dead-end a sale.
                ManualCodeEntry(onSubmit = accept)
            }
        }
    }
}

/**
 * Manual code entry (1.5 A2): the digits under a damaged barcode,
 * typed and submitted — the value feeds the dialog's single acceptance
 * path, exactly like a decode.
 */
@Composable
private fun ManualCodeEntry(onSubmit: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PremiumTextField(
            value = text,
            onValueChange = { text = it },
            label = "إدخال الرقم يدوياً",
            keyboardType = KeyboardType.Text,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.size(8.dp))
        TextButton(
            onClick = {
                val code = text.trim()
                if (code.isNotEmpty()) {
                    text = ""
                    onSubmit(code)
                }
            },
            enabled = text.isNotBlank()
        ) { Text("إدخال") }
    }
}

/** The ZXing viewfinder, resumed/paused with the composition lifecycle. */
@Composable
private fun ScannerView(continuous: Boolean, torchOn: Boolean, onBarcode: (String) -> Unit) {
    val context = LocalContext.current
    // Acceptance-gate state for continuous mode: the last code DELIVERED to the
    // caller and when. Held outside the view's remember block so the callback —
    // created once with the view — always reads the live values.
    var lastAcceptedCode by remember { mutableStateOf<String?>(null) }
    var lastAcceptedAt by remember { mutableStateOf(0L) }
    val barcodeView = remember {
        DecoratedBarcodeView(context).apply {
            // dev.6: orientation-proof decoding — set BEFORE
            // decodeContinuous so the decoder thread is created with
            // this factory (see RotationTolerantDecoder above).
            getBarcodeView().decoderFactory = RotationTolerantDecoderFactory()
            setStatusText("وجّه الكاميرا نحو الباركود")
            decodeContinuous(object : BarcodeCallback {
                override fun barcodeResult(result: BarcodeResult?) {
                    val text = result?.text?.takeIf { it.isNotBlank() } ?: return
                    if (continuous) {
                        val now = System.currentTimeMillis()
                        if (text == lastAcceptedCode && now - lastAcceptedAt < SAME_CODE_WINDOW_MS) {
                            return // same code still in frame: swallow completely
                        }
                        lastAcceptedCode = text
                        lastAcceptedAt = now
                    }
                    onBarcode(text)
                }

                override fun possibleResultPoints(resultPoints: List<ResultPoint>?) = Unit
            })
        }
    }
    // Torch (1.5 A2): the embedded ZXing view owns the camera torch.
    LaunchedEffect(torchOn) {
        if (torchOn) barcodeView.setTorchOn() else barcodeView.setTorchOff()
    }
    DisposableEffect(barcodeView) {
        barcodeView.resume()
        onDispose { barcodeView.pause() }
    }
    AndroidView(factory = { barcodeView }, modifier = Modifier.fillMaxSize())
}
