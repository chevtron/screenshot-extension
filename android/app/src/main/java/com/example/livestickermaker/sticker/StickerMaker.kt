package com.example.livestickermaker.sticker

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

data class StickerSettings(
    val startMs: Long,
    val lengthMs: Long,
    val removeBackground: Boolean,
)

class MadeSticker(val webp: ByteArray, val trayIconPng: ByteArray)

class StickerTooBigException :
    Exception("This clip has too much detail to fit WhatsApp's size limit. Try a shorter clip.")

/** Turns part of a video or GIF into a WhatsApp animated sticker. */
object StickerMaker {
    /** WhatsApp's rules for animated stickers. */
    const val SIZE = 512
    const val MAX_BYTES = 500 * 1024
    const val MAX_LENGTH_MS = 5_000L    // WhatsApp allows 10 s; shorter keeps files small
    const val TRAY_SIZE = 96

    private const val BASE_FPS = 12
    private val FALLBACK_FPS = listOf(12, 10, 8, 6)
    private val QUALITIES = listOf(80, 65, 50, 38, 28)

    suspend fun make(
        context: Context,
        source: ClipSource,
        settings: StickerSettings,
        onProgress: (fraction: Float, message: String) -> Unit,
    ): MadeSticker = withContext(Dispatchers.Default) {
        val lengthMs = settings.lengthMs.coerceIn(200, MAX_LENGTH_MS)
        val count = max(2, (lengthMs * BASE_FPS / 1000).toInt())
        val times = (0 until count).map { settings.startMs + it * 1000L / BASE_FPS }

        // 1. Grab the frames.
        onProgress(0f, "Grabbing frames…")
        val extractSide = if (settings.removeBackground) 720 else SIZE
        val grabbed = source.framesAt(times, extractSide) { i ->
            onProgress(0.3f * (i + 1) / count, "Grabbing frames…")
        }
        if (grabbed.size < 2) throw UnsupportedClipException()

        // 2. Cut out the subject, if asked.
        val frames = if (settings.removeBackground) {
            BackgroundRemover().use { remover ->
                grabbed.mapIndexed { i, frame ->
                    onProgress(0.3f + 0.4f * (i + 1) / grabbed.size, "Removing the background…")
                    remover.cutOut(frame).also { if (it !== frame) frame.recycle() }
                }
            }
        } else grabbed

        // 3. Fit each frame into a 512 x 512 square.
        onProgress(0.72f, "Shaping your sticker…")
        val area = if (settings.removeBackground) subjectArea(frames) else null
        val squares = frames.map { frame ->
            toSquare(frame, area, roundCorners = !settings.removeBackground).also { frame.recycle() }
        }
        val trayIcon = trayIcon(squares[squares.size / 2])

        // 4. Save as an animated WebP, lowering quality (then smoothness) until it fits.
        onProgress(0.8f, "Saving your sticker…")
        val cache = HashMap<Pair<Int, Int>, ByteArray>()
        try {
            for (fps in FALLBACK_FPS) {
                val picks = pickFrames(count, fps)
                for (quality in QUALITIES) {
                    val webpFrames = picks.mapIndexed { n, index ->
                        val bytes = cache.getOrPut(index to quality) { encodeFrame(squares[index], quality) }
                        WebPMuxer.Frame(bytes, frameDuration(n, fps))
                    }
                    val file = WebPMuxer.mux(webpFrames, SIZE, SIZE)
                    if (file.size <= MAX_BYTES) {
                        onProgress(1f, "Done!")
                        return@withContext MadeSticker(file, trayIcon)
                    }
                }
            }
        } finally {
            squares.forEach { it.recycle() }
        }
        throw StickerTooBigException()
    }

    /** Which of the grabbed frames to keep for a given frame rate. */
    private fun pickFrames(count: Int, fps: Int): List<Int> {
        if (fps >= BASE_FPS) return (0 until count).toList()
        val kept = (count.toLong() * fps / BASE_FPS).toInt().coerceAtLeast(2)
        return (0 until kept).map { min(count - 1, (it.toLong() * BASE_FPS / fps).toInt()) }.distinct()
    }

    /** Frame lengths that add up exactly, with no rounding drift. */
    private fun frameDuration(n: Int, fps: Int): Int =
        ((n + 1) * 1000.0 / fps).roundToLong().toInt() - (n * 1000.0 / fps).roundToLong().toInt()

    /** The part of the frames where the cut-out subject appears (across the whole clip). */
    private fun subjectArea(frames: List<Bitmap>): Rect? {
        var left = Int.MAX_VALUE; var top = Int.MAX_VALUE; var right = -1; var bottom = -1
        for (frame in frames) {
            val w = frame.width; val h = frame.height
            val pixels = IntArray(w * h)
            frame.getPixels(pixels, 0, w, 0, 0, w, h)
            for (y in 0 until h) {
                val row = y * w
                for (x in 0 until w) {
                    if ((pixels[row + x] ushr 24) > 40) {
                        if (x < left) left = x
                        if (x > right) right = x
                        if (y < top) top = y
                        if (y > bottom) bottom = y
                    }
                }
            }
        }
        if (right < 0) return null
        return Rect(left, top, right + 1, bottom + 1)
    }

    private fun toSquare(frame: Bitmap, area: Rect?, roundCorners: Boolean): Bitmap {
        val out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val src = area ?: Rect(0, 0, frame.width, frame.height)
        val margin = if (area != null) 16f else 0f        // WhatsApp suggests a small margin
        val room = SIZE - 2 * margin
        val scale = min(room / src.width(), room / src.height())
        val w = src.width() * scale
        val h = src.height() * scale
        val dst = RectF((SIZE - w) / 2, (SIZE - h) / 2, (SIZE + w) / 2, (SIZE + h) / 2)
        if (roundCorners) {
            val radius = min(w, h) * 0.08f
            canvas.clipPath(Path().apply { addRoundRect(dst, radius, radius, Path.Direction.CW) })
        }
        canvas.drawBitmap(frame, src, dst, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        return out
    }

    private fun trayIcon(square: Bitmap): ByteArray {
        val small = Bitmap.createScaledBitmap(square, TRAY_SIZE, TRAY_SIZE, true)
        return ByteArrayOutputStream().use { out ->
            small.compress(Bitmap.CompressFormat.PNG, 100, out)
            if (small !== square) small.recycle()
            out.toByteArray()
        }
    }

    @Suppress("DEPRECATION")
    private fun encodeFrame(bitmap: Bitmap, quality: Int): ByteArray =
        ByteArrayOutputStream().use { out ->
            val format = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY
            else Bitmap.CompressFormat.WEBP // lossy on older Android when quality < 100
            bitmap.compress(format, quality.coerceAtMost(99), out)
            out.toByteArray()
        }

    /** Rounds a length to the nearest tenth of a second, for display. */
    fun seconds(ms: Long): String = "%.1f".format(ms / 1000.0)
}
