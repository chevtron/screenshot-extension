package com.example.livestickermaker.sticker

import java.io.ByteArrayOutputStream

/**
 * Builds an animated WebP file (the format WhatsApp uses for moving stickers)
 * out of ordinary still WebP images.
 *
 * Android can save a single picture as WebP but can't make animated ones, so
 * we save each frame on its own and then stitch them together here. The
 * layout follows Google's WebP container specification:
 * RIFF header → VP8X (features) → ANIM (looping) → one ANMF per frame.
 */
object WebPMuxer {

    class Frame(val webp: ByteArray, val durationMs: Int)

    private class Chunk(val fourCC: String, val data: ByteArray)

    /** Stitches [frames] into one looping animation. All frames must be [width] x [height]. */
    fun mux(frames: List<Frame>, width: Int, height: Int, loopCount: Int = 0): ByteArray {
        require(frames.isNotEmpty()) { "No frames" }
        require(width in 1..16384 && height in 1..16384) { "Bad size" }

        var hasAlpha = false
        val frameChunks = ByteArrayOutputStream()

        for (frame in frames) {
            val chunks = parseChunks(frame.webp)
            val image = chunks.filter { it.fourCC == "ALPH" || it.fourCC == "VP8 " || it.fourCC == "VP8L" }
            val bitstream = image.firstOrNull { it.fourCC == "VP8 " || it.fourCC == "VP8L" }
                ?: throw IllegalArgumentException("Frame has no picture data")
            if (image.any { it.fourCC == "ALPH" } || (bitstream.fourCC == "VP8L" && vp8lHasAlpha(bitstream.data))) {
                hasAlpha = true
            }
            val (frameWidth, frameHeight) = bitstreamSize(bitstream)
            require(frameWidth == width && frameHeight == height) {
                "Frame is ${frameWidth}x$frameHeight but should be ${width}x$height"
            }

            val payload = ByteArrayOutputStream()
            payload.write24(0)                  // X offset / 2
            payload.write24(0)                  // Y offset / 2
            payload.write24(frameWidth - 1)
            payload.write24(frameHeight - 1)
            payload.write24(frame.durationMs.coerceIn(1, 0xFFFFFF))
            payload.write(0b10)                 // don't blend with the previous frame; no disposal
            for (chunk in image) payload.writeChunk(chunk.fourCC, chunk.data)
            frameChunks.writeChunk("ANMF", payload.toByteArray())
        }

        val vp8x = ByteArrayOutputStream()
        vp8x.write(0x02 or (if (hasAlpha) 0x10 else 0)) // animation (+ alpha) flags
        vp8x.write24(0)                                  // reserved
        vp8x.write24(width - 1)
        vp8x.write24(height - 1)

        val anim = ByteArrayOutputStream()
        anim.write32(0)                                  // background colour: transparent
        anim.write(loopCount and 0xFF)
        anim.write((loopCount shr 8) and 0xFF)           // 0 = loop forever

        val body = ByteArrayOutputStream()
        body.writeChunk("VP8X", vp8x.toByteArray())
        body.writeChunk("ANIM", anim.toByteArray())
        frameChunks.writeTo(body)

        val out = ByteArrayOutputStream()
        out.write("RIFF".toByteArray(Charsets.US_ASCII))
        out.write32(4 + body.size())
        out.write("WEBP".toByteArray(Charsets.US_ASCII))
        body.writeTo(out)
        return out.toByteArray()
    }

    private fun parseChunks(file: ByteArray): List<Chunk> {
        require(file.size >= 12 && String(file, 0, 4, Charsets.US_ASCII) == "RIFF" &&
            String(file, 8, 4, Charsets.US_ASCII) == "WEBP") { "Not a WebP file" }
        val end = minOf(file.size, 8 + read32(file, 4))
        val chunks = mutableListOf<Chunk>()
        var offset = 12
        while (offset + 8 <= end) {
            val fourCC = String(file, offset, 4, Charsets.US_ASCII)
            val size = read32(file, offset + 4)
            val start = offset + 8
            require(size >= 0 && start + size <= end) { "Broken WebP chunk" }
            chunks += Chunk(fourCC, file.copyOfRange(start, start + size))
            offset = start + size + (size and 1)
        }
        return chunks
    }

    private fun bitstreamSize(chunk: Chunk): Pair<Int, Int> {
        val d = chunk.data
        return if (chunk.fourCC == "VP8 ") {
            // Key frame header: 3 bytes of frame tag, start code 9D 01 2A, then 14-bit width/height.
            require(d.size >= 10 && d[3] == 0x9D.toByte() && d[4] == 0x01.toByte() && d[5] == 0x2A.toByte()) {
                "Bad VP8 data"
            }
            val w = ((d[6].toInt() and 0xFF) or ((d[7].toInt() and 0xFF) shl 8)) and 0x3FFF
            val h = ((d[8].toInt() and 0xFF) or ((d[9].toInt() and 0xFF) shl 8)) and 0x3FFF
            w to h
        } else {
            // VP8L: signature 0x2F, then 14 bits (width - 1) and 14 bits (height - 1).
            require(d.size >= 5 && d[0] == 0x2F.toByte()) { "Bad VP8L data" }
            val bits = (d[1].toInt() and 0xFF) or ((d[2].toInt() and 0xFF) shl 8) or
                ((d[3].toInt() and 0xFF) shl 16) or ((d[4].toInt() and 0xFF) shl 24)
            ((bits and 0x3FFF) + 1) to (((bits shr 14) and 0x3FFF) + 1)
        }
    }

    private fun vp8lHasAlpha(d: ByteArray): Boolean =
        d.size >= 5 && ((d[4].toInt() shr 4) and 1) == 1

    private fun read32(b: ByteArray, at: Int): Int =
        (b[at].toInt() and 0xFF) or ((b[at + 1].toInt() and 0xFF) shl 8) or
            ((b[at + 2].toInt() and 0xFF) shl 16) or ((b[at + 3].toInt() and 0xFF) shl 24)

    private fun ByteArrayOutputStream.write24(v: Int) {
        write(v and 0xFF); write((v shr 8) and 0xFF); write((v shr 16) and 0xFF)
    }

    private fun ByteArrayOutputStream.write32(v: Int) {
        write24(v); write((v shr 24) and 0xFF)
    }

    private fun ByteArrayOutputStream.writeChunk(fourCC: String, data: ByteArray) {
        write(fourCC.toByteArray(Charsets.US_ASCII))
        write32(data.size)
        write(data)
        if (data.size % 2 == 1) write(0)
    }
}
