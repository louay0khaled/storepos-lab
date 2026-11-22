package com.louay.storepos.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.LruCache
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

/**
 * Product images live as plain files under filesDir/products/ — Room stores only the path.
 * The camera is the system camera app (TakePicture contract), so no CameraX dependency is needed.
 *
 * v1.1 smoothness: every image is downscaled AT SAVE TIME to a max dimension of 1024px and
 * re-encoded as JPEG q85, so files stay small, decoding is cheap, and backups stay light.
 * Display decoding goes through a small in-memory LruCache so lists never re-decode while scrolling.
 *
 * v1.7: product photos picked/captured in the product form go through a 3:4
 * crop (EXIF-normalized decode → crop → [saveCropped] at ≤900×1200, ≤~250KB).
 *
 * v1.8: the interactive crop-confirmation screen is GONE (owner: «اختر الصورة
 * والتطبيق يقصها كما هو الحال وتنتهي المهمة»). Intake is now fully automatic:
 * pick/capture → EXIF-normalized decode → [centerCropTo34] → [saveCropped] —
 * one tap, done. The legacy adopt/import paths remain as decode-failure
 * fallbacks inside the auto-crop entry points.
 */
class ImageStore(private val context: Context) {

    private val productsDir: File
        get() = File(context.filesDir, "products").apply { mkdirs() }

    private val cameraDir: File
        get() = File(context.filesDir, "camera").apply { mkdirs() }

    /** Creates an empty file (plus its FileProvider Uri) for the system camera to write into. */
    fun newCameraTarget(): Pair<File, Uri> {
        val file = File(cameraDir, "capture_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, authority(), file)
        return file to uri
    }

    /** Downscales a finished camera capture into products/ and returns its absolute path. */
    fun adoptCameraCapture(captureFile: File): String? {
        if (!captureFile.exists() || captureFile.length() == 0L) return null
        val dest = File(productsDir, "img_${System.currentTimeMillis()}.jpg")
        val ok = downscaleInto(captureFile, dest)
        captureFile.delete()
        return if (ok) dest.absolutePath else null
    }

    /** Imports a gallery image into products/, downscaled, and returns its absolute path. */
    fun importFromGallery(uri: Uri): String? {
        val dest = File(productsDir, "img_${System.currentTimeMillis()}.jpg")
        val bitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream)
        } ?: return null
        val ok = writeScaled(bitmap, dest)
        if (!bitmap.isRecycled) bitmap.recycle()
        return if (ok) dest.absolutePath else null
    }

    fun deleteImage(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching { File(path).delete() }
        evictFromCache(path)
    }

    // ------------------------------------------------------------------
    // Owner logo (v1.9). One file — filesDir/logo/store_logo.png — always
    // PNG so a transparent logo stays transparent on invoices and sheets.
    // Capped at 512px: plenty for a drawer header, an invoice header box
    // and a thermal raster, and it keeps the Base64 backup copy small.
    // ------------------------------------------------------------------

    /** The canonical logo file (may not exist yet). */
    fun logoFile(): File = File(context.filesDir, "logo").apply { mkdirs() }
        .resolve("store_logo.png")

    /**
     * Imports a gallery image as THE logo: EXIF-normalized decode →
     * downscale to ≤512px → PNG (alpha preserved). Overwrites any previous
     * logo. Returns the canonical path; throws when the image cannot be
     * decoded or written so the caller can surface an honest error.
     */
    fun importLogo(uri: Uri): String {
        val decoded = decodeGalleryForCrop(uri)
            ?: throw IllegalStateException("تعذّرت قراءة الصورة المختارة")
        val scaled = downscaleTo(decoded, LOGO_MAX)
        val dest = logoFile()
        val ok = runCatching {
            FileOutputStream(dest).use { out ->
                scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            dest.length() > 0
        }.getOrDefault(false)
        if (scaled !== decoded && !scaled.isRecycled) scaled.recycle()
        if (!decoded.isRecycled) decoded.recycle()
        if (!ok) throw IllegalStateException("تعذّر حفظ الشعار")
        evictFromCache(dest.absolutePath)
        return dest.absolutePath
    }

    /** Decodes the logo for outputs/UI (sampled, cached) — null when unset/gone. */
    fun loadLogoBitmap(path: String, maxSizePx: Int = LOGO_MAX): Bitmap? =
        decodeSampled(path, maxSizePx)

    /**
     * Backup restore (v1.9): writes decoded PNG bytes as the logo file and
     * returns its path; null when the bytes are not a decodable image.
     */
    fun writeLogoPng(bytes: ByteArray): String? {
        if (BitmapFactory.decodeByteArray(bytes, 0, bytes.size) == null) return null
        val dest = logoFile()
        val ok = runCatching {
            FileOutputStream(dest).use { it.write(bytes) }
            dest.length() > 0
        }.getOrDefault(false)
        if (!ok) return null
        evictFromCache(dest.absolutePath)
        return dest.absolutePath
    }

    /** Removes the logo file (backup import without a logo = full restore). */
    fun deleteLogo() {
        val file = logoFile()
        runCatching { file.delete() }
        evictFromCache(file.absolutePath)
    }

    // ------------------------------------------------------------------
    // 3:4 photo pipeline (v1.7 cropper → v1.8 automatic center-crop).
    //
    // The v1.6 pipeline decoded camera/gallery images RAW — BitmapFactory
    // ignores EXIF, so portrait shots from the system camera (stored rotated
    // with an EXIF orientation tag) could land sideways. The decoders below
    // normalize EXIF; v1.8 then center-crops to 3:4 with NO user interaction
    // and saves through [saveCropped]. Both sources take the identical path.
    // ------------------------------------------------------------------

    /**
     * Center-crops [bitmap] to an exact 3:4 (portrait) frame — the automatic
     * replacement for the v1.7 interactive cropper (v1.8). Wider sources lose
     * their sides, taller sources lose top/bottom equally. Returns the source
     * itself when it is already 3:4 (within rounding).
     */
    fun centerCropTo34(bitmap: Bitmap): Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= 0 || height <= 0) return bitmap
        val targetRatio = 3f / 4f
        val currentRatio = width.toFloat() / height.toFloat()
        return when {
            kotlin.math.abs(currentRatio - targetRatio) < 0.01f -> bitmap
            currentRatio > targetRatio -> {
                val newWidth = (height * targetRatio).toInt().coerceIn(1, width)
                Bitmap.createBitmap(bitmap, (width - newWidth) / 2, 0, newWidth, height)
            }
            else -> {
                val newHeight = (width / targetRatio).toInt().coerceIn(1, height)
                Bitmap.createBitmap(bitmap, 0, (height - newHeight) / 2, width, newHeight)
            }
        }
    }

    /**
     * Camera intake (v1.8): decode (EXIF-normalized) → automatic center-crop
     * → save. Falls back to the legacy adopt path when decoding fails, so a
     * photo is never lost to a decode edge case.
     */
    fun importCameraAutoCrop(captureFile: File): String? {
        val bitmap = decodeCameraForCrop(captureFile)
        if (bitmap != null) {
            val cropped = centerCropTo34(bitmap)
            val path = saveCropped(cropped)
            if (cropped !== bitmap && !cropped.isRecycled) cropped.recycle()
            if (!bitmap.isRecycled) bitmap.recycle()
            if (path != null) {
                captureFile.delete()
                return path
            }
        }
        return adoptCameraCapture(captureFile)
    }

    /** Gallery intake (v1.8): the identical automatic path as the camera's. */
    fun importGalleryAutoCrop(uri: Uri): String? {
        val bitmap = decodeGalleryForCrop(uri)
        if (bitmap != null) {
            val cropped = centerCropTo34(bitmap)
            val path = saveCropped(cropped)
            if (cropped !== bitmap && !cropped.isRecycled) cropped.recycle()
            if (!bitmap.isRecycled) bitmap.recycle()
            if (path != null) return path
        }
        return importFromGallery(uri)
    }

    /** Decodes a finished camera capture: EXIF-normalized, ≤2048px. */
    fun decodeCameraForCrop(captureFile: File): Bitmap? {
        if (!captureFile.exists() || captureFile.length() == 0L) return null
        val orientation = runCatching {
            ExifInterface(captureFile.absolutePath)
                .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val bitmap = decodeSampledFile(captureFile, CROP_SOURCE_MAX) ?: return null
        return applyOrientation(bitmap, orientation)
    }

    /** Decodes a gallery image: EXIF-normalized, ≤2048px. */
    fun decodeGalleryForCrop(uri: Uri): Bitmap? {
        val orientation = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream)
                    .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
        val bitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream)
        } ?: return null
        val oriented = applyOrientation(bitmap, orientation)
        return downscaleTo(oriented, CROP_SOURCE_MAX)
    }

    /**
     * Saves a 3:4 crop into products/: downscaled to at most 900×1200 and
     * JPEG-encoded at q80, stepping down to q70/q60 until the file is
     * ≤ ~250KB (a final q60 write happens regardless — a slightly larger file
     * beats losing the photo). Returns the absolute path. Backup format v4
     * embeds whatever this writes, unchanged.
     */
    fun saveCropped(bitmap: Bitmap): String? {
        val dest = File(productsDir, "img_${System.currentTimeMillis()}.jpg")
        val scaled = downscaleTo(bitmap, CROPPED_MAX_WIDTH, CROPPED_MAX_HEIGHT)
        val ok = runCatching {
            var bytes: ByteArray? = null
            for (quality in listOf(80, 70, 60)) {
                val out = java.io.ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
                bytes = out.toByteArray()
                if (bytes.size <= TARGET_MAX_BYTES) break
            }
            FileOutputStream(dest).use { it.write(bytes ?: ByteArray(0)) }
            dest.length() > 0
        }.getOrDefault(false)
        if (scaled !== bitmap && !scaled.isRecycled) scaled.recycle()
        return if (ok) dest.absolutePath else null
    }

    private fun decodeSampledFile(file: File, maxDimension: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        val largest = maxOf(bounds.outWidth, bounds.outHeight)
        while (largest / sample > maxDimension) sample *= 2
        return BitmapFactory.decodeFile(
            file.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = sample }
        )
    }

    /** Scales [bitmap] down so its largest side is ≤ [maxDimension] (no-op if already small). */
    private fun downscaleTo(bitmap: Bitmap, maxDimension: Int): Bitmap =
        downscaleTo(bitmap, maxDimension, maxDimension)

    private fun downscaleTo(bitmap: Bitmap, maxWidth: Int, maxHeight: Int): Bitmap {
        if (bitmap.width <= maxWidth && bitmap.height <= maxHeight) return bitmap
        val ratio = minOf(
            maxWidth.toFloat() / bitmap.width,
            maxHeight.toFloat() / bitmap.height
        )
        val scaled = Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * ratio).toInt().coerceAtLeast(1),
            (bitmap.height * ratio).toInt().coerceAtLeast(1),
            true
        )
        if (scaled !== bitmap && !bitmap.isRecycled) bitmap.recycle()
        return scaled
    }

    /** Applies an EXIF orientation (rotations + flips) — returns a new bitmap when transformed. */
    private fun applyOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f); matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f); matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap && !bitmap.isRecycled) bitmap.recycle()
        return rotated
    }

    private fun authority(): String = "${context.packageName}.fileprovider"

    /** Decodes [source] (sampled first), scales to MAX_DIMENSION and writes JPEG q85 to [dest]. */
    private fun downscaleInto(source: File, dest: File): Boolean {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(source.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            // Not a decodable image — keep the original bytes rather than losing the photo.
            return runCatching {
                source.copyTo(dest, overwrite = true)
                dest.length() > 0
            }.getOrDefault(false)
        }
        var sample = 1
        val largest = maxOf(bounds.outWidth, bounds.outHeight)
        while (largest / sample > MAX_DIMENSION * 2) sample *= 2
        val bitmap = BitmapFactory.decodeFile(
            source.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = sample }
        ) ?: return false
        val ok = writeScaled(bitmap, dest)
        if (!bitmap.isRecycled) bitmap.recycle()
        return ok
    }

    private fun writeScaled(bitmap: Bitmap, dest: File): Boolean {
        val largest = maxOf(bitmap.width, bitmap.height)
        val scaled = if (largest > MAX_DIMENSION) {
            val ratio = MAX_DIMENSION.toFloat() / largest
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * ratio).toInt().coerceAtLeast(1),
                (bitmap.height * ratio).toInt().coerceAtLeast(1),
                true
            )
        } else bitmap
        val ok = runCatching {
            FileOutputStream(dest).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            }
            dest.length() > 0
        }.getOrDefault(false)
        if (scaled !== bitmap && !scaled.isRecycled) scaled.recycle()
        return ok
    }

    companion object {
        private const val MAX_DIMENSION = 1024
        private const val JPEG_QUALITY = 85

        /** Owner-logo cap (v1.9): the largest side of the stored PNG. */
        private const val LOGO_MAX = 512

        // v1.7 crop pipeline bounds: source decoded at ≤2048px for editing,
        // crops saved at ≤900×1200 (exact 3:4) targeting ≤250KB per image so
        // Base64-embedded backups (format v4) stay reasonable.
        private const val CROP_SOURCE_MAX = 2048
        private const val CROPPED_MAX_WIDTH = 900
        private const val CROPPED_MAX_HEIGHT = 1200
        private const val TARGET_MAX_BYTES = 250 * 1024

        /**
         * ~32MB bitmap cache keyed by path + requested size + file mtime,
         * so lists never re-decode the same image while scrolling.
         */
        private val bitmapCache = object : LruCache<String, Bitmap>(32 * 1024) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
        }

        private fun cacheKey(path: String, maxSizePx: Int): String =
            "$path|$maxSizePx|${File(path).lastModified()}"

        private fun evictFromCache(path: String) {
            val prefix = "$path|"
            bitmapCache.snapshot().keys.filter { it.startsWith(prefix) }
                .forEach { bitmapCache.remove(it) }
        }

        /** Cache-only lookup (no decoding) — lets composables render instantly on rebind. */
        fun cachedBitmap(path: String, maxSizePx: Int = 512): Bitmap? {
            if (!File(path).exists()) return null
            return bitmapCache.get(cacheKey(path, maxSizePx))
        }

        /** Memory-safe decode with down-sampling, served from the LruCache when possible. */
        fun decodeSampled(path: String, maxSizePx: Int = 512): Bitmap? {
            val file = File(path)
            if (!file.exists()) return null
            val key = cacheKey(path, maxSizePx)
            bitmapCache.get(key)?.let { return it }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            val largest = maxOf(bounds.outWidth, bounds.outHeight)
            while (largest / sample > maxSizePx * 2) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bitmap = BitmapFactory.decodeFile(path, opts) ?: return null
            bitmapCache.put(key, bitmap)
            return bitmap
        }
    }
}
