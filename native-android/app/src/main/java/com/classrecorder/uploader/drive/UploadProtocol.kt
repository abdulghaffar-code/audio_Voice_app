package com.classrecorder.uploader.drive

import java.io.IOException

object UploadProtocol {
    fun nextOffset(range: String?, total: Long): Long {
        if (range == null) return 0
        val match = Regex("bytes=0-(\\d+)").matchEntire(range) ?: throw IOException("Invalid Drive acknowledgement range.")
        val end = match.groupValues[1].toLongOrNull() ?: throw IOException("Invalid Drive acknowledgement offset.")
        if (end < 0 || end >= total) throw IOException("Drive acknowledged bytes outside the recording.")
        return end + 1
    }
}
