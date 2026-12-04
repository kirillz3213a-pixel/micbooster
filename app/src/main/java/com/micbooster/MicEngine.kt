package com.micbooster

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Микрофон -> Boost -> (наушники и/или WAV-файл).
 * Работает в фоновом потоке. Настройки Boost меняются на лету.
 */
class MicEngine(private val sampleRate: Int = 48000) {

    val boost = Boost(sampleRate)

    @Volatile
    private var running = false
    private var worker: Thread? = null

    var onStatus: ((String) -> Unit)? = null

    val isRunning: Boolean
        get() = running

    /**
     * @param listen играть усиленный звук в наушники
     * @param file   если не null — писать усиленный звук в этот WAV-файл
     */
    fun start(listen: Boolean, file: File?) {
        if (running) return
        running = true
        worker = Thread({ loop(listen, file) }, "mic-boost").also { it.start() }
    }

    fun stop() {
        running = false
        worker?.join(2000)
        worker = null
    }

    @SuppressLint("MissingPermission")
    private fun loop(listen: Boolean, file: File?) {
        val inMin = AudioRecord.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(inMin, 4096) * 2
        )
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            report("Микрофон не открылся. Проверь разрешение.")
            recorder.release()
            running = false
            return
        }

        var track: AudioTrack? = null
        if (listen) {
            val outMin = AudioTrack.getMinBufferSize(
                sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT
            )
            track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(maxOf(outMin, 4096) * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }

        var raf: RandomAccessFile? = null
        var dataBytes = 0L
        if (file != null) {
            file.parentFile?.mkdirs()
            raf = RandomAccessFile(file, "rw").also {
                it.setLength(0)
                it.write(ByteArray(44)) // заголовок WAV, заполним в конце
            }
        }

        val buf = ShortArray(maxOf(inMin, 4096) / 2)
        val bytes = ByteArray(buf.size * 2)

        boost.reset()
        recorder.startRecording()
        track?.play()
        report(
            buildString {
                append("Идёт обработка")
                if (track != null) append(" → наушники")
                if (file != null) append(" → запись: ${file.name}")
            }
        )

        try {
            while (running) {
                val n = recorder.read(buf, 0, buf.size)
                if (n <= 0) continue
                boost.process(buf, n)
                track?.write(buf, 0, n)
                if (raf != null) {
                    for (i in 0 until n) {
                        val v = buf[i].toInt()
                        bytes[2 * i] = (v and 0xFF).toByte()
                        bytes[2 * i + 1] = ((v shr 8) and 0xFF).toByte()
                    }
                    raf.write(bytes, 0, n * 2)
                    dataBytes += n * 2L
                }
            }
        } catch (e: Exception) {
            report("Ошибка: ${e.message}")
        } finally {
            running = false
            try { recorder.stop() } catch (_: Exception) {}
            recorder.release()
            track?.let {
                try { it.stop() } catch (_: Exception) {}
                it.release()
            }
            raf?.let {
                writeWavHeader(it, dataBytes)
                it.close()
            }
            report(if (file != null) "Остановлено. Файл сохранён: ${file.name}" else "Остановлено")
        }
    }

    private fun writeWavHeader(raf: RandomAccessFile, dataLen: Long) {
        val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray())
        h.putInt((36 + dataLen).toInt())
        h.put("WAVE".toByteArray())
        h.put("fmt ".toByteArray())
        h.putInt(16)
        h.putShort(1.toShort())                 // PCM
        h.putShort(1.toShort())                 // моно
        h.putInt(sampleRate)
        h.putInt(sampleRate * 2)                // байт в секунду
        h.putShort(2.toShort())                 // блок выравнивания
        h.putShort(16.toShort())                // бит на отсчёт
        h.put("data".toByteArray())
        h.putInt(dataLen.toInt())
        raf.seek(0)
        raf.write(h.array())
    }

    private fun report(msg: String) {
        onStatus?.invoke(msg)
    }
}
