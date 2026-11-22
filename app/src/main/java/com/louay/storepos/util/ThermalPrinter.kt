package com.louay.storepos.util

import android.bluetooth.BluetoothSocket
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import com.louay.storepos.data.local.InvoiceWithItems
import com.louay.storepos.data.local.PurchaseWithItems
import com.louay.storepos.data.session.ThermalPrinterSettings
import com.louay.storepos.util.DisplayUnit
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * ESC/POS thermal printing over a raw Bluetooth SPP socket (v1.6) — no SDK, no
 * dependency, no network. The invoice is rasterized by [ThermalInvoiceRenderer]
 * and sent as GS v 0 image bands, so Arabic prints as shaped pixels. Every call
 * runs on Dispatchers.IO, closes its socket in `finally`, and reports failures
 * as Arabic-message Results: printing can NEVER fail or block a sale.
 */
object ThermalPrinter {

    /** Standard Serial Port Profile UUID exposed by virtually all thermal printers. */
    private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    private val CMD_INIT = byteArrayOf(0x1B, 0x40)              // ESC @
    private val CMD_DRAWER = byteArrayOf(0x1B, 0x70, 0x00, 0x32, 0xFA.toByte()) // ESC p 0
    private val CMD_FEED = byteArrayOf(0x1B, 0x64, 0x05)        // ESC d 5
    private val CMD_CUT = byteArrayOf(0x1D, 0x56, 0x00)         // GS V 0 (full cut)

    /** Prints one invoice. Never throws — failures arrive as [Result.failure] with Arabic text. */
    suspend fun printInvoice(
        context: Context,
        settings: ThermalPrinterSettings,
        data: InvoiceWithItems,
        storeName: String,
        storePhone: String,
        remainingOverride: Double? = null,
        logo: Bitmap? = null,
        paidOverride: Double? = null,
        returnsTotal: Double = 0.0,
        displayUnit: DisplayUnit = DisplayUnit.OLD
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            send(settings) { out ->
                val bitmap = ThermalInvoiceRenderer.render(
                    data, storeName, storePhone, settings.widthDots, remainingOverride,
                    logo = logo, paidOverride = paidOverride, returnsTotal = returnsTotal,
                    displayUnit = displayUnit,
                    regularTypeface = AppFonts.regular(context),
                    emphasisTypeface = AppFonts.medium(context),
                    shopNameTypeface = AppFonts.black(context)
                )
                out.write(rasterBytes(bitmap))
                bitmap.recycle()
            }
        }.recoverCatching { e ->
            throw IllegalStateException(friendlyMessage(e), e)
        }
    }

    /**
     * Prints one PURCHASE invoice (v1.2-dev.4) — same socket framing and
     * failure contract as [printInvoice], rasterized by
     * [ThermalPurchaseRenderer]. Never throws.
     */
    suspend fun printPurchase(
        context: Context,
        settings: ThermalPrinterSettings,
        data: PurchaseWithItems,
        storeName: String,
        storePhone: String,
        logo: Bitmap? = null,
        remainingOverride: Double? = null,
        displayUnit: DisplayUnit = DisplayUnit.OLD
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            send(settings) { out ->
                val bitmap = ThermalPurchaseRenderer.render(
                    data, storeName, storePhone, settings.widthDots,
                    logo = logo, remainingOverride = remainingOverride,
                    displayUnit = displayUnit,
                    regularTypeface = AppFonts.regular(context),
                    emphasisTypeface = AppFonts.medium(context),
                    shopNameTypeface = AppFonts.black(context)
                )
                out.write(rasterBytes(bitmap))
                bitmap.recycle()
            }
        }.recoverCatching { e ->
            throw IllegalStateException(friendlyMessage(e), e)
        }
    }

    /** Prints the small test page used by the Settings printer card. */
    suspend fun printTest(
        context: Context,
        settings: ThermalPrinterSettings,
        storeName: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            send(settings) { out ->
                val bitmap = ThermalInvoiceRenderer.renderTest(
                    storeName, settings.widthDots,
                    regularTypeface = AppFonts.regular(context),
                    emphasisTypeface = AppFonts.medium(context),
                    shopNameTypeface = AppFonts.black(context)
                )
                out.write(rasterBytes(bitmap))
                bitmap.recycle()
            }
        }.recoverCatching { e ->
            throw IllegalStateException(friendlyMessage(e), e)
        }
    }

    /**
     * Opens the socket, frames the job (init → optional drawer pulse → body →
     * feed → cut) and ALWAYS closes. [body] writes only the raster payload.
     */
    private fun send(settings: ThermalPrinterSettings, body: (java.io.OutputStream) -> Unit) {
        val mac = settings.mac?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("لم يتم اختيار طابعة حرارية بعد — اخترها من الإعدادات")
        val adapter = adapterOrNull()
            ?: throw IllegalStateException("البلوتوث غير متاح على هذا الجهاز")
        if (!adapter.isEnabled) {
            throw IllegalStateException("البلوتوث مغلق — فعّله ثم حاول مجددًا")
        }
        val device = try {
            adapter.getRemoteDevice(mac)
        } catch (e: Exception) {
            throw IllegalStateException("الطابعة المختارة غير موجودة — أعد اختيارها من الإعدادات")
        }
        try {
            adapter.cancelDiscovery()
        } catch (_: SecurityException) {
            // Discovery state is best-effort; connecting is what matters.
        }
        var socket: BluetoothSocket? = null
        try {
            socket = device.createRfcommSocketToServiceRecord(SPP_UUID)
            socket.connect()
            val out = socket.outputStream
            out.write(CMD_INIT)
            // Drawer pulse FIRST when enabled (the drawer pops as the receipt starts).
            if (settings.drawerPulse) out.write(CMD_DRAWER)
            body(out)
            out.write(CMD_FEED)
            out.write(CMD_CUT)
            out.flush()
        } catch (e: SecurityException) {
            throw IllegalStateException("إذن البلوتوث غير ممنوح — امنحه من الإعدادات ثم حاول مجددًا")
        } catch (e: Exception) {
            throw IllegalStateException("تعذّر الاتصال بالطابعة — تأكد أنها مشغّلة ومقترنة وقريبة")
        } finally {
            try {
                socket?.close()
            } catch (_: Exception) {
                // Closing a dead socket must never surface.
            }
        }
    }

    private fun adapterOrNull(): android.bluetooth.BluetoothAdapter? =
        // AppCompat-free lookup via a system service needs a Context; the adapter
        // is process-global, so the deprecated static accessor is the pragmatic
        // route here (wrapped and null-safe).
        @Suppress("DEPRECATION")
        runCatching { android.bluetooth.BluetoothAdapter.getDefaultAdapter() }.getOrNull()

    private fun friendlyMessage(e: Throwable): String =
        e.message?.takeIf { it.isNotBlank() } ?: "فشلت الطباعة الحرارية"

    /**
     * Converts a bitmap to ESC/POS raster commands (GS v 0) in horizontal bands.
     * Pixels darker than the threshold become dots; bytes are packed MSB-first.
     */
    private fun rasterBytes(bitmap: Bitmap): ByteArray {
        val width = bitmap.width
        val height = bitmap.height
        val bytesPerRow = (width + 7) / 8
        val out = ByteArrayOutputStream(height * (bytesPerRow + 8))
        val pixels = IntArray(width)
        val bandHeight = 128
        var y = 0
        while (y < height) {
            val band = minOf(bandHeight, height - y)
            out.write(
                byteArrayOf(
                    0x1D, 0x76, 0x30, 0x00,
                    (bytesPerRow and 0xFF).toByte(), ((bytesPerRow shr 8) and 0xFF).toByte(),
                    (band and 0xFF).toByte(), ((band shr 8) and 0xFF).toByte()
                )
            )
            for (row in 0 until band) {
                bitmap.getPixels(pixels, 0, width, 0, y + row, width, 1)
                val rowBytes = ByteArray(bytesPerRow)
                var byteIndex = 0
                var current = 0
                var bitCount = 0
                for (x in 0 until width) {
                    val p = pixels[x]
                    val luminance =
                        (Color.red(p) * 299 + Color.green(p) * 587 + Color.blue(p) * 114) / 1000
                    if (luminance < 160) current = current or (0x80 shr bitCount)
                    bitCount++
                    if (bitCount == 8) {
                        rowBytes[byteIndex++] = current.toByte()
                        current = 0
                        bitCount = 0
                    }
                }
                if (bitCount > 0) rowBytes[byteIndex] = current.toByte()
                out.write(rowBytes)
            }
            y += band
        }
        return out.toByteArray()
    }
}
