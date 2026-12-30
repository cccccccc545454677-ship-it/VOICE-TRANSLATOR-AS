package com.voice.translator.app
import org.vosk.Model
import org.vosk.Recognizer
import java.io.Closeable

/**
 * Offline English speech recognizer.
 * Input must be raw PCM: 16 kHz, mono, signed 16-bit little-endian.
 * The selected video's audio still needs decoding/resampling before it is passed here.
 */
class OfflineEnglishRecognizer(model: Model) : Closeable {
    private val recognizer = Recognizer(model, 16_000.0f)

    @Synchronized
    fun acceptPcm16Mono(audio: ByteArray): String? {
        val completed = recognizer.acceptWaveForm(audio, audio.size)
        return if (completed) recognizer.result else null
    }

    @Synchronized
    fun finish(): String = recognizer.finalResult

    override fun close() {
        recognizer.close()
    }
}
