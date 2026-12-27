package com.qatati.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File
import kotlin.math.min

/**
 * On-device OCR (Tesseract, Arabic + English) used for importing inventory from images
 * and scanned/image-only PDF files. Fully offline: the traineddata files are bundled in
 * the APK assets and copied to app storage on first use.
 */
object OcrEngine {

    private const val ASSET_DIR = "tessdata"
    private val TRAINED_FILES = listOf("ara.traineddata", "eng.traineddata")

    private var baseApi: TessBaseAPI? = null
    private var assetsCopied = false

    @Synchronized
    private fun ensureEngine(context: Context): TessBaseAPI {
        val appContext = context.applicationContext
        val root = File(appContext.filesDir, "tesseract")
        val tessdata = File(root, "tessdata")
        if (!assetsCopied || TRAINED_FILES.any { !File(tessdata, it).exists() }) {
            if (!tessdata.exists()) tessdata.mkdirs()
            TRAINED_FILES.forEach { name ->
                val out = File(tessdata, name)
                if (!out.exists() || out.length() < 1024) {
                    appContext.assets.open("$ASSET_DIR/$name").use { input ->
                        val tmp = File(tessdata, "$name.tmp")
                        tmp.outputStream().use { output -> input.copyTo(output) }
                        if (out.exists()) out.delete()
                        tmp.renameTo(out)
                    }
                }
            }
            assetsCopied = true
        }
        baseApi?.let { return it }
        val api = TessBaseAPI()
        val ok = api.init(root.absolutePath + "/", "ara+eng", TessBaseAPI.OEM_LSTM_ONLY)
        if (!ok) {
            runCatching { api.recycle() }
            throw IllegalStateException("تعذر تهيئة محرك OCR")
        }
        baseApi = api
        return api
    }

    @Synchronized
    fun recognizeBitmap(context: Context, bitmap: Bitmap): String {
        val api = ensureEngine(context)
        return try {
            api.setImage(bitmap)
            api.getUTF8Text().orEmpty()
        } catch (e: Exception) {
            throw IllegalStateException("فشل التعرف الضوئي: ${e.message ?: "خطأ غير معروف"}")
        } finally {
            runCatching { api.clear() }
        }
    }

    /** Decodes an image URI, fixes EXIF rotation and scales it to a good OCR size. */
    fun decodeBitmap(context: Context, uri: Uri, maxDim: Int = 2200): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0) return null
        var sample = 1
        while (maxOf(w, h) / sample > maxDim * 2) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        var bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
        val orientation = runCatching {
            resolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        }
        if (!matrix.isIdentity) {
            bitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }
        if (maxOf(bitmap.width, bitmap.height) < 1000) {
            bitmap = Bitmap.createScaledBitmap(bitmap, bitmap.width * 2, bitmap.height * 2, true)
        }
        return bitmap
    }

    fun recognizeUri(context: Context, uri: Uri): String {
        val bitmap = decodeBitmap(context, uri) ?: throw IllegalStateException("تعذر فتح الصورة")
        return try {
            recognizeBitmap(context, bitmap)
        } finally {
            runCatching { if (!bitmap.isRecycled) bitmap.recycle() }
        }
    }

    /** Renders pages of a PDF (e.g. a scanned image-only PDF) and OCRs each one. */
    fun recognizePdf(context: Context, uri: Uri, maxPages: Int = 6): String {
        val pfd: ParcelFileDescriptor = context.contentResolver.openFileDescriptor(uri, "r")
            ?: throw IllegalStateException("تعذر فتح PDF")
        val sb = StringBuilder()
        try {
            PdfRenderer(pfd).use { renderer ->
                val pages = min(renderer.pageCount, maxPages)
                for (i in 0 until pages) {
                    renderer.openPage(i).use { page ->
                        val targetW = 1650
                        val targetH = (targetW.toFloat() * page.height / page.width).toInt().coerceAtLeast(1)
                        val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        sb.append(recognizeBitmap(context, bmp)).append("\n\n")
                        bmp.recycle()
                    }
                }
            }
        } finally {
            runCatching { pfd.close() }
        }
        return sb.toString()
    }
}
