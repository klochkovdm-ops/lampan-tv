package com.egron.lampan.raop

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Test

class AirPlaySyncPacketTest {
    @Test
    fun initialAndPeriodicSyncRequestTwoSecondsEvenAcrossRtpWrap() {
        for (first in listOf(true, false)) {
            for (rtp in listOf(0L, 17_600L, 88_200L, 0xFFFF_FFF0L, 0x1_0000_0010L)) {
                val packet = AirPlaySyncPacket.encode(first, rtp, 0x1234_5678_9ABC_DEF0L)
                assertEquals(20, packet.size)
                val bytes = ByteBuffer.wrap(packet)
                assertEquals(if (first) 0x90 else 0x80, bytes.get().toInt() and 0xFF)
                assertEquals(0xD4, bytes.get().toInt() and 0xFF)
                assertEquals(7, bytes.short.toInt())
                val playbackRtp = bytes.int.toLong() and 0xFFFF_FFFFL
                assertEquals(0x1234_5678_9ABC_DEF0L, bytes.long)
                val currentRtp = bytes.int.toLong() and 0xFFFF_FFFFL
                assertEquals(rtp and 0xFFFF_FFFFL, currentRtp)
                assertEquals(88_200L, (currentRtp - playbackRtp) and 0xFFFF_FFFFL)
            }
        }
    }

    @Test
    fun raopWirePacketsAndAirPlay2FormatGiveSamePlaybackTimeAfterPreroll() {
        val loopback = InetAddress.getByName("127.0.0.1")
        DatagramSocket(0, loopback).use { receiver ->
            receiver.soTimeout = 2_000
            DatagramSocket(0, loopback).use { sender ->
                val session = RaopSession("127.0.0.1").also { it.renderLatencyMs = 2000 }
                session.setupForTest(
                    "test", "test", "127.0.0.1", receiver.localPort, null,
                    sender, sender, receiver.localPort,
                )
                // Exercise the production AP1 sender, including its RTP advance.
                session.sendFrame(ByteArray(352 * 4))
                receive(receiver) // initial sync
                receive(receiver) // silent preroll audio
                session.synchronizeAt(10_000L)
                val initial = receive(receiver)
                val anchor = ByteBuffer.wrap(initial).getLong(8)
                val ap2 = AirPlaySyncPacket.encode(true, 88_200L, anchor)
                assertEquals(playbackTime(ap2, 88_200L), playbackTime(initial, 352L), 0.000001)

                // AP1 emits its next periodic sync before packet 125.
                repeat(124) {
                    session.sendFrame(ByteArray(352 * 4))
                    receive(receiver)
                }
                session.sendFrame(ByteArray(352 * 4))
                val periodic = receive(receiver)
                receive(receiver)
                assertEquals(0x80, periodic[0].toInt() and 0xFF)
                val periodicBytes = ByteBuffer.wrap(periodic)
                val periodicAp2 = AirPlaySyncPacket.encode(
                    false, 88_200L + 124L * 352, periodicBytes.getLong(8),
                )
                assertEquals(
                    playbackTime(periodicAp2, 88_200L + 124L * 352),
                    playbackTime(periodic, 125L * 352),
                    0.000001,
                )
            }
        }
    }

    @Test
    fun experimentalLatencyIsEncodedInFramesAndBounded() {
        for ((ms, frames) in listOf(0 to 2205, 50 to 2205, 100 to 4410, 250 to 11025, 2000 to 88200, 4000 to 88200)) {
            assertEquals(frames, AirPlaySyncPacket.requestedFrames(ms))
            assertEquals(minOf(11025, frames), AirPlaySyncPacket.announcedMinimumFrames(ms))
            val bytes = ByteBuffer.wrap(AirPlaySyncPacket.encode(true, 10L, 0L, frames))
            val due = bytes.getInt(4).toLong() and 0xFFFF_FFFFL
            val next = bytes.getInt(16).toLong() and 0xFFFF_FFFFL
            assertEquals(frames.toLong(), (next - due) and 0xFFFF_FFFFL)
        }
        assertEquals(11025, AirPlaySyncPacket.reportedLatencyFrames(mapOf("audio-latency" to " 11025 "))!!)
        assertEquals(null, AirPlaySyncPacket.reportedLatencyFrames(mapOf("Audio-Latency" to "-1")))
        assertEquals(null, AirPlaySyncPacket.reportedLatencyFrames(mapOf("Audio-Latency" to "unknown")))
    }

    @Test
    fun negativeCorrectionAppliesToInitialExplicitAndPeriodicSyncOnly() {
        val loopback = InetAddress.getByName("127.0.0.1")
        DatagramSocket(0, loopback).use { receiver ->
            receiver.soTimeout = 2_000
            DatagramSocket(0, loopback).use { sender ->
                val session = RaopSession("127.0.0.1").also {
                    it.renderLatencyMs = 250
                    it.playbackOffsetMs = -900
                    assertEquals(-500, it.playbackOffsetMs)
                    it.playbackOffsetMs = 50
                    assertEquals(0, it.playbackOffsetMs)
                    it.playbackOffsetMs = -450
                    it.networkClock = NetworkClock(10_000_000_000L, 0L) { 0L }
                }
                session.setupForTest("test", "test", "127.0.0.1", receiver.localPort, null,
                    sender, sender, receiver.localPort)
                session.sendFrame(ByteArray(352 * 4))
                val first = receive(receiver)
                receive(receiver)
                assertEquals(ntpFromUnixNanos(9_550_000_000L), ByteBuffer.wrap(first).getLong(8))
                session.synchronizeAt(20_000L)
                val anchored = receive(receiver)
                assertEquals(ntpFromUnixNanos(19_550_000_000L), ByteBuffer.wrap(anchored).getLong(8))
                repeat(124) {
                    session.sendFrame(ByteArray(352 * 4))
                    receive(receiver)
                }
                session.sendFrame(ByteArray(352 * 4))
                val periodic = receive(receiver)
                receive(receiver)
                val expected = 19_550_000_000L + 124L * 352 * 1_000_000_000L / 44_100L
                assertEquals(ntpFromUnixNanos(expected), ByteBuffer.wrap(periodic).getLong(8))
                val bytes = ByteBuffer.wrap(periodic)
                val due = bytes.getInt(4).toLong() and 0xFFFF_FFFFL
                val current = bytes.getInt(16).toLong() and 0xFFFF_FFFFL
                assertEquals(11_025L, (current - due) and 0xFFFF_FFFFL)
            }
        }
    }

    // Interpret the wire as a receiver: the earlier RTP field is due at NTP;
    // the current audio sample plays later by their unsigned frame difference.
    private fun playbackTime(packet: ByteArray, audioRtp: Long): Double {
        val bytes = ByteBuffer.wrap(packet)
        val dueRtp = bytes.getInt(4).toLong() and 0xFFFF_FFFFL
        val ntp = bytes.getLong(8)
        val seconds = (ntp ushr 32).toDouble() +
            (ntp and 0xFFFF_FFFFL).toDouble() / 4_294_967_296.0
        return seconds + ((audioRtp - dueRtp) and 0xFFFF_FFFFL) / 44_100.0
    }

    private fun receive(socket: DatagramSocket): ByteArray {
        val packet = DatagramPacket(ByteArray(2_048), 2_048)
        socket.receive(packet)
        return packet.data.copyOf(packet.length)
    }
}
