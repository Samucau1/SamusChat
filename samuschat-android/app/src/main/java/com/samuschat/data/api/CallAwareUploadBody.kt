package com.samuschat.data.api

import okhttp3.RequestBody
import okio.BufferedSink
import okio.ForwardingSink
import okio.Buffer
import okio.buffer
import com.samuschat.ui.call.CallMediaService

/** Reserve uplink for voice while a foreground call is running (96 KiB/s per upload). */
internal class CallAwareUploadBody(private val delegate: RequestBody, private val calling: () -> Boolean = { CallMediaService.active }) : RequestBody() {
    override fun contentType() = delegate.contentType()
    override fun contentLength() = delegate.contentLength()
    override fun isOneShot() = delegate.isOneShot()
    override fun writeTo(sink: BufferedSink) {
        var next = System.nanoTime()
        val paced = object : ForwardingSink(sink) {
            override fun write(source: Buffer, byteCount: Long) {
                var remaining = byteCount
                while (remaining > 0) {
                    val chunk = minOf(8192, remaining)
                    if (calling()) {
                        val now = System.nanoTime()
                        next = maxOf(now, next)
                        val wait = next - now
                        if (wait > 0) Thread.sleep(wait / 1_000_000, (wait % 1_000_000).toInt())
                        next += chunk * 1_000_000_000L / (96 * 1024)
                    } else next = System.nanoTime()
                    super.write(source, chunk); remaining -= chunk
                }
            }
        }.buffer()
        delegate.writeTo(paced)
        paced.flush()
    }
}
