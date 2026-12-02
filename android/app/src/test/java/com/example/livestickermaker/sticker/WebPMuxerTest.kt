package com.example.livestickermaker.sticker

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.File

/**
 * Checks that the sticker "stitcher" builds animated WebP files in the right
 * layout. The sample frames in src/test/resources/webp were made with a
 * standard WebP encoder (one with see-through areas, one without).
 */
class WebPMuxerTest {

    private fun frame(name: String, ms: Int = 100) = WebPMuxer.Frame(
        javaClass.getResourceAsStream("/webp/$name")!!.readBytes(), ms
    )

    private fun u32(b: ByteArray, at: Int) =
        (b[at].toInt() and 0xFF) or ((b[at + 1].toInt() and 0xFF) shl 8) or
            ((b[at + 2].toInt() and 0xFF) shl 16) or ((b[at + 3].toInt() and 0xFF) shl 24)

    private fun u24(b: ByteArray, at: Int) =
        (b[at].toInt() and 0xFF) or ((b[at + 1].toInt() and 0xFF) shl 8) or ((b[at + 2].toInt() and 0xFF) shl 16)

    /** Returns the top-level chunk names, checking every size adds up. */
    private fun topChunks(file: ByteArray): List<Pair<String, Int>> {
        assertEquals("RIFF", String(file, 0, 4))
        assertEquals("WEBP", String(file, 8, 4))
        assertEquals(file.size - 8, u32(file, 4))
        val out = mutableListOf<Pair<String, Int>>()
        var o = 12
        while (o < file.size) {
            val size = u32(file, o + 4)
            out += String(file, o, 4) to o
            o += 8 + size + (size and 1)
        }
        assertEquals("chunks must end exactly at the end of the file", file.size, o)
        return out
    }

    private fun save(name: String, bytes: ByteArray) {
        val dir = File(System.getProperty("user.dir"), "build/test-webp").apply { mkdirs() }
        File(dir, name).writeBytes(bytes)
    }

    @Test
    fun seeThroughStickerHasCorrectLayout() {
        val out = WebPMuxer.mux(listOf(frame("alpha0.webp", 80), frame("alpha1.webp", 120), frame("alpha2.webp")), 512, 512)
        save("alpha_anim.webp", out)
        val chunks = topChunks(out)
        assertEquals(listOf("VP8X", "ANIM", "ANMF", "ANMF", "ANMF"), chunks.map { it.first })

        val vp8x = chunks[0].second + 8
        assertEquals(0x12, out[vp8x].toInt() and 0xFF)  // animation + alpha
        assertEquals(511, u24(out, vp8x + 4))
        assertEquals(511, u24(out, vp8x + 7))

        val anim = chunks[1].second + 8
        assertEquals(0, u32(out, anim))      // transparent background
        assertEquals(0, u24(out, anim + 4) and 0xFFFF) // loop forever

        val firstFrame = chunks[2].second + 8
        assertEquals(511, u24(out, firstFrame + 6))
        assertEquals(511, u24(out, firstFrame + 9))
        assertEquals(80, u24(out, firstFrame + 12))
        assertEquals("ALPH", String(out, firstFrame + 16, 4))
        assertEquals(120, u24(out, chunks[3].second + 8 + 12))
    }

    @Test
    fun solidStickerHasNoAlphaFlag() {
        val out = WebPMuxer.mux(listOf(frame("opaque0.webp"), frame("opaque1.webp"), frame("opaque2.webp")), 512, 512)
        save("opaque_anim.webp", out)
        val chunks = topChunks(out)
        assertEquals(0x02, out[chunks[0].second + 8].toInt() and 0xFF)
        assertEquals("VP8 ", String(out, chunks[2].second + 8 + 16, 4))
    }

    @Test
    fun pictureDataIsCopiedUnchanged() {
        val input = frame("opaque1.webp").webp
        val out = WebPMuxer.mux(listOf(WebPMuxer.Frame(input, 100)), 512, 512)
        // The single frame's VP8 chunk should be byte-for-byte the input's VP8 chunk.
        val inChunk = input.copyOfRange(12, input.size)
        val at = topChunks(out)[2].second + 8 + 16
        assertArrayEquals(inChunk, out.copyOfRange(at, at + inChunk.size))
    }

    @Test
    fun wrongSizedFrameIsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            WebPMuxer.mux(listOf(frame("alpha0.webp"), frame("small.webp")), 512, 512)
        }
    }

    @Test
    fun notAWebPIsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            WebPMuxer.mux(listOf(WebPMuxer.Frame(ByteArray(40), 100)), 512, 512)
        }
    }
}
