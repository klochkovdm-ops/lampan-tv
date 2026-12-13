package com.egron.lampan.raop

import java.nio.ByteBuffer

/** Shared realtime NTP sync format for AirPlay 1 and AirPlay 2. */
internal object AirPlaySyncPacket {
    const val MIN_LATENCY_FRAMES = 11_025
    const val RENDER_LATENCY_FRAMES = 88_200
    const val EXPERIMENTAL_MIN_MS = 50
    const val MAX_MS = 2000

    fun requestedFrames(milliseconds: Int): Int = milliseconds.coerceIn(EXPERIMENTAL_MIN_MS, MAX_MS) * 441 / 10

    // Maintain the historical 250 ms SDP minimum for ordinary profiles;
    // request a smaller minimum only when the user explicitly selects one.
    fun announcedMinimumFrames(milliseconds: Int): Int = minOf(MIN_LATENCY_FRAMES, requestedFrames(milliseconds))

    fun reportedLatencyFrames(headers: Map<String, String>): Int? = headers.entries
        .firstOrNull { it.key.equals("Audio-Latency", ignoreCase = true) }
        ?.value?.trim()?.toIntOrNull()?.takeIf { it in 0..441_000 }

    fun encode(first: Boolean, rtpTimestamp: Long, ntpTimestamp: Long, renderLatencyFrames: Int = RENDER_LATENCY_FRAMES): ByteArray =
        ByteBuffer.allocate(20).apply {
            put(if (first) 0x90.toByte() else 0x80.toByte())
            put(0xD4.toByte())
            putShort(7)
            // The receiver derives playback latency from the difference between
            // these RTP fields. A shared NTP anchor alone does not align sound
            // when the two protocols request different latencies.
            putInt((rtpTimestamp - renderLatencyFrames).toInt())
            putLong(ntpTimestamp)
            putInt(rtpTimestamp.toInt())
        }.array()
}
