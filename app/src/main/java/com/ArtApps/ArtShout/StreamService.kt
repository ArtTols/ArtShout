// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 ArtApps

package com.ArtApps.ArtShout

import android.annotation.SuppressLint
import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.*
import android.os.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.math.abs
import kotlin.math.log10

enum class Status { IDLE, CONNECTING, LIVE }
data class StreamState(val status: Status = Status.IDLE, val level: Float = 0f, val error: String? = null)

private const val RATE = 44100

class StreamService : Service() {
    companion object { val state = MutableStateFlow(StreamState()) }

    @Volatile private var stopping = false
    private var socket: Socket? = null
    private var worker: Thread? = null

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null || intent.action == "stop") { shutdown(); return START_NOT_STICKY }
        if (worker?.isAlive == true) return START_NOT_STICKY

        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("live", "Streaming", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 0,
            Intent(this, StreamService::class.java).setAction("stop"), PendingIntent.FLAG_IMMUTABLE)
        val note = Notification.Builder(this, "live")
            .setSmallIcon(R.drawable.ic_mic).setContentTitle("ArtShout is using the microphone")
            .addAction(Notification.Action.Builder(null, "Stop", stop).build())
            .setOngoing(true).build()
        if (Build.VERSION.SDK_INT >= 30)
            startForeground(1, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        else startForeground(1, note)

        stopping = false
        state.value = StreamState(Status.CONNECTING)
        worker = Thread { stream(intent.extras!!) }.apply { start() }
        return START_NOT_STICKY
    }

    private fun shutdown() {
        stopping = true
        runCatching { socket?.close() }
        if (worker?.isAlive != true) stopSelf()
    }

    override fun onDestroy() { stopping = true; runCatching { socket?.close() } }

    @SuppressLint("MissingPermission", "WakelockTimeout")
    private fun stream(cfg: Bundle) {
        var recorder: AudioRecord? = null
        var codec: MediaCodec? = null
        var error: String? = null
        val wake = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ArtShout:stream")
        try {
            wake.acquire()
            fun text(key: String) = cfg.getString(key).orEmpty().replace("\r", "").replace("\n", "")
            val kbps = cfg.getInt("bitrate", 128)

            // SHOUTcast v1: sources connect to the listener port + 1
            val s = Socket().also { socket = it }
            s.connect(InetSocketAddress(text("host"), cfg.getInt("port") + 1), 10_000)
            s.soTimeout = 10_000
            val out = s.getOutputStream()
            out.write("${text("password")}\r\n".toByteArray())
            val reply = s.getInputStream().bufferedReader().readLine().orEmpty()
            check(reply.startsWith("OK")) { "Server refused: ${reply.ifBlank { "no reply" }}" }
            out.write(("icy-name:${text("name")}\r\nicy-genre:${text("genre")}\r\nicy-url:\r\n" +
                "icy-pub:${if (cfg.getBoolean("public")) 1 else 0}\r\nicy-br:$kbps\r\n" +
                "content-type:audio/aacp\r\n\r\n").toByteArray())

            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 1).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, kbps * 1000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 4096)
            }
            val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).also { codec = it }
            enc.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            enc.start()

            val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val rec = AudioRecord(MediaRecorder.AudioSource.MIC, RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, maxOf(min * 4, 16384)).also { recorder = it }
            rec.startRecording()
            check(rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "Microphone is unavailable" }

            val pcm = ShortArray(1024)
            val info = MediaCodec.BufferInfo()
            var samples = 0L
            while (!stopping) {
                val i = enc.dequeueInputBuffer(10_000)
                if (i >= 0) {
                    val n = rec.read(pcm, 0, pcm.size)
                    check(n >= 0) { "Microphone read failed ($n)" }
                    val buf = enc.getInputBuffer(i)!!
                    buf.clear()
                    buf.order(java.nio.ByteOrder.nativeOrder()).asShortBuffer().put(pcm, 0, n)
                    enc.queueInputBuffer(i, 0, n * 2, samples * 1_000_000 / RATE, 0)
                    samples += n
                    var peak = 1
                    for (k in 0 until n) peak = maxOf(peak, abs(pcm[k].toInt()))
                    val level = ((20 * log10(peak / 32768f) + 48) / 48).coerceIn(0f, 1f)
                    state.value = StreamState(Status.LIVE, level)
                }
                var o = enc.dequeueOutputBuffer(info, 0)
                while (o >= 0) {
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0 && info.size > 0) {
                        val frame = ByteArray(info.size + 7)
                        adts(frame)
                        enc.getOutputBuffer(o)!!.apply { position(info.offset) }.get(frame, 7, info.size)
                        out.write(frame)
                    }
                    enc.releaseOutputBuffer(o, false)
                    o = enc.dequeueOutputBuffer(info, 0)
                }
            }
        } catch (e: Exception) {
            if (!stopping) error = e.message ?: e.javaClass.simpleName
        } finally {
            runCatching { recorder?.release() }
            runCatching { codec?.release() }
            runCatching { socket?.close() }
            if (wake.isHeld) wake.release()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            state.value = StreamState(error = error)
        }
    }

    /** 7-byte ADTS header: AAC-LC, 44.1 kHz, mono. */
    private fun adts(f: ByteArray) {
        val len = f.size
        intArrayOf(0xFF, 0xF1, 0x50, 0x40 or (len shr 11), (len shr 3) and 0xFF,
            ((len and 7) shl 5) or 0x1F, 0xFC).forEachIndexed { i, v -> f[i] = v.toByte() }
    }
}
