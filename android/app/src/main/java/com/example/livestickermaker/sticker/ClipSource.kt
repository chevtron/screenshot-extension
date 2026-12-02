package com.example.livestickermaker.sticker

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.bumptech.glide.gifdecoder.GifDecoder
import com.bumptech.glide.gifdecoder.StandardGifDecoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import kotlin.math.max
import kotlin.math.roundToInt

/** Something we can pull still frames out of: a video or a GIF. */
interface ClipSource : Closeable {
    val durationMs: Long

    /** One frame, shrunk so its longest side is at most [maxSide] pixels. */
    suspend fun frameAt(timeMs: Long, maxSide: Int): Bitmap?

    /** Several frames in time order (one per entry in [timesMs]). */
    suspend fun framesAt(timesMs: List<Long>, maxSide: Int, onFrame: (Int) -> Unit = {}): List<Bitmap>

    companion object {
        /** Opens a picked file, or throws [UnsupportedClipException] for still photos etc. */
        suspend fun open(context: Context, uri: Uri): ClipSource = withContext(Dispatchers.IO) {
            val type = context.contentResolver.getType(uri) ?: ""
            when {
                type == "image/gif" -> GifClipSource.load(context, uri)
                type.startsWith("video/") -> VideoClipSource(context, uri)
                looksLikeGif(context, uri) -> GifClipSource.load(context, uri)
                else -> throw UnsupportedClipException()
            }
        }

        private fun looksLikeGif(context: Context, uri: Uri): Boolean =
            context.contentResolver.openInputStream(uri)?.use { input ->
                val header = ByteArray(4)
                input.read(header) == 4 && String(header, Charsets.US_ASCII) == "GIF8"
            } ?: false
    }
}

class UnsupportedClipException :
    Exception("Please choose a video or an animated GIF. Still photos can't be turned into moving stickers.")

/** Frames from a video file. */
class VideoClipSource(context: Context, uri: Uri) : ClipSource {
    private val retriever = MediaMetadataRetriever()
    private val lock = Mutex()
    override val durationMs: Long

    init {
        try {
            retriever.setDataSource(context, uri)
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (e: Exception) {
            retriever.release()
            throw UnsupportedClipException()
        }
        if (durationMs <= 0L) {
            retriever.release()
            throw UnsupportedClipException()
        }
    }

    override suspend fun frameAt(timeMs: Long, maxSide: Int): Bitmap? = withContext(Dispatchers.IO) {
        lock.withLock { grab(timeMs, maxSide) }
    }

    override suspend fun framesAt(timesMs: List<Long>, maxSide: Int, onFrame: (Int) -> Unit): List<Bitmap> =
        withContext(Dispatchers.IO) {
            lock.withLock {
                timesMs.mapIndexedNotNull { index, t -> grab(t, maxSide).also { onFrame(index) } }
            }
        }

    private fun grab(timeMs: Long, maxSide: Int): Bitmap? {
        val frame = retriever.getScaledFrameAtTime(
            timeMs.coerceIn(0, durationMs) * 1000,
            MediaMetadataRetriever.OPTION_CLOSEST,
            maxSide,
            maxSide,
        ) ?: return null
        return if (frame.config == Bitmap.Config.ARGB_8888) frame
        else frame.copy(Bitmap.Config.ARGB_8888, false).also { frame.recycle() }
    }

    override fun close() = retriever.release()
}

/** Frames from an animated GIF. */
class GifClipSource private constructor(private val bytes: ByteArray) : ClipSource {
    private val lock = Mutex()
    private val frameStarts: LongArray
    override val durationMs: Long

    init {
        val decoder = newDecoder()
        val count = decoder.frameCount
        if (count < 2) throw UnsupportedClipException()
        frameStarts = LongArray(count)
        var t = 0L
        for (i in 0 until count) {
            frameStarts[i] = t
            t += max(20, decoder.getDelay(i))
        }
        durationMs = t
    }

    private fun newDecoder(): StandardGifDecoder {
        val decoder = StandardGifDecoder(SimpleBitmapProvider)
        decoder.setDefaultBitmapConfig(Bitmap.Config.ARGB_8888)
        val status = decoder.read(bytes)
        if (status != GifDecoder.STATUS_OK) throw UnsupportedClipException()
        return decoder
    }

    override suspend fun frameAt(timeMs: Long, maxSide: Int): Bitmap? =
        framesAt(listOf(timeMs), maxSide).firstOrNull()

    override suspend fun framesAt(timesMs: List<Long>, maxSide: Int, onFrame: (Int) -> Unit): List<Bitmap> =
        withContext(Dispatchers.Default) {
            lock.withLock {
                // GIF frames build on each other, so we play through the GIF once from
                // the start and keep a copy of the frame showing at each wanted time.
                val decoder = newDecoder()
                val wanted = timesMs.map { it.coerceIn(0, durationMs - 1) }
                val result = ArrayList<Bitmap>(wanted.size)
                var next = 0
                for (i in frameStarts.indices) {
                    if (next >= wanted.size) break
                    decoder.advance()
                    // Every frame must be decoded, even unwanted ones, because each
                    // frame is drawn on top of the one before it.
                    val frame = decoder.nextFrame ?: continue
                    val frameEnd = if (i + 1 < frameStarts.size) frameStarts[i + 1] else Long.MAX_VALUE
                    while (next < wanted.size && wanted[next] < frameEnd) {
                        result += scaled(frame, maxSide)
                        onFrame(next)
                        next++
                    }
                }
                decoder.clear()
                result
            }
        }

    private fun scaled(frame: Bitmap, maxSide: Int): Bitmap {
        val longest = max(frame.width, frame.height)
        val scale = maxSide.toFloat() / longest
        val w = max(1, (frame.width * scale).roundToInt())
        val h = max(1, (frame.height * scale).roundToInt())
        return Bitmap.createScaledBitmap(frame, w, h, true).let {
            if (it === frame) frame.copy(Bitmap.Config.ARGB_8888, false) else it
        }
    }

    override fun close() {}

    companion object {
        suspend fun load(context: Context, uri: Uri): GifClipSource = withContext(Dispatchers.IO) {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw UnsupportedClipException()
            GifClipSource(bytes)
        }
    }
}

/** Gives the GIF decoder plain new memory each time it asks. */
private object SimpleBitmapProvider : GifDecoder.BitmapProvider {
    override fun obtain(width: Int, height: Int, config: Bitmap.Config): Bitmap =
        Bitmap.createBitmap(width, height, config)

    override fun release(bitmap: Bitmap) {}
    override fun obtainByteArray(size: Int): ByteArray = ByteArray(size)
    override fun release(bytes: ByteArray) {}
    override fun obtainIntArray(size: Int): IntArray = IntArray(size)
    override fun release(array: IntArray) {}
}
