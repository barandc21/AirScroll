package com.airscroll.app.vision

import java.nio.ByteBuffer

/** CameraX RGBA pixels are four bytes. Some camera HALs align each row to a larger boundary. */
internal class RgbaRows {
    private var packed: ByteBuffer? = null

    fun read(buffer: ByteBuffer, width: Int, height: Int, pixelStride: Int, rowStride: Int): ByteBuffer {
        val rowBytes = width * pixelStride
        require(pixelStride == 4 && rowStride >= rowBytes)
        buffer.rewind()
        if (rowStride == rowBytes) return buffer
        val size = rowBytes * height
        val rows = packed?.takeIf { it.capacity() >= size }
            ?: ByteBuffer.allocateDirect(size).also { packed = it }
        rows.clear()
        val end = buffer.limit()
        require(end >= (height - 1) * rowStride + rowBytes)
        for (row in 0 until height) {
            val start = row * rowStride
            buffer.limit(start + rowBytes)
            buffer.position(start)
            rows.put(buffer)
        }
        buffer.limit(end)
        rows.flip()
        return rows
    }
}
