package com.voice.translator.as

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import org.json.JSONObject
import org.json.JSONArray
import org.vosk.Model
import org.vosk.Recognizer
import java.io.Closeable
import java.io.File
import java.nio.ByteOrder

/**
 * Decodes an extracted audio file to PCM16, downmixes it to mono,
 * resamples it to 16 kHz, and feeds it to Vosk entirely on-device.
 */
object OfflineAudioTranscriber {
    data class TimedSegment(val text: String, val startMs: Long, val endMs: Long)

    fun transcribe(file: File, model: Model): String =
        transcribeSegments(file, model).joinToString(" ") { it.text }

    fun transcribeSegments(file: File, model: Model): List<TimedSegment> {
        if (!file.exists() || file.length() == 0L) {
            throw IllegalArgumentException("فایل صوتی پیدا نشد یا خالی است.")
        }
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        val recognizer = Recognizer(model, 16_000.0f)
        val completedParts = mutableListOf<TimedSegment>()
        recognizer.setWords(true)
        try {
            extractor.setDataSource(file.absolutePath)
            var track = -1
            var inputFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val candidate = extractor.getTrackFormat(i)
                val mime = candidate.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    track = i
                    inputFormat = candidate
                    break
                }
            }
            if (track < 0 || inputFormat == null) {
                throw IllegalArgumentException("مسیر صوتی در فایل پیدا نشد.")
            }
            extractor.selectTrack(track)
            val mime = inputFormat.getString(MediaFormat.KEY_MIME)
                ?: throw IllegalArgumentException("قالب صوتی ناشناخته است.")
            decoder = MediaCodec.createDecoderByType(mime)
            decoder.configure(inputFormat, null, null, 0)
            decoder.start()

            val info = MediaCodec.BufferInfo()
            var inputEnded = false
            var outputEnded = false
            var sourceRate = inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var resampleAccumulator = 0L

            while (!outputEnded) {
                if (!inputEnded) {
                    val inputIndex = decoder.dequeueInputBuffer(10_000)
                    if (inputIndex >= 0) {
                        val inputBuffer = decoder.getInputBuffer(inputIndex)
                            ?: throw IllegalStateException("ورودی رمزگشا در دسترس نیست.")
                        inputBuffer.clear()
                        val sampleSize = extractor.readSampleData(inputBuffer, 0)
                        if (sampleSize < 0) {
                            decoder.queueInputBuffer(inputIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputEnded = true
                        } else {
                            decoder.queueInputBuffer(inputIndex, 0, sampleSize, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                val outputIndex = decoder.dequeueOutputBuffer(info, 10_000)
                when {
                    outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val decoded = decoder.outputFormat
                        if (decoded.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sourceRate = decoded.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (decoded.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = decoded.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                        val pcmEncoding = if (decoded.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            decoded.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        } else {
                            android.media.AudioFormat.ENCODING_PCM_16BIT
                        }
                        if (pcmEncoding != android.media.AudioFormat.ENCODING_PCM_16BIT) {
                            throw IllegalArgumentException("این قالب خروجی صوتی ۱۶ بیتی پشتیبانی نمی‌شود.")
                        }
                    }
                    outputIndex >= 0 -> {
                        val outputBuffer = decoder.getOutputBuffer(outputIndex)
                        if (outputBuffer != null && info.size > 0) {
                            outputBuffer.position(info.offset)
                            outputBuffer.limit(info.offset + info.size)
                            val pcm = outputBuffer.slice().order(ByteOrder.LITTLE_ENDIAN)
                            val frameBytes = channels * 2
                            val mono16k = java.io.ByteArrayOutputStream()
                            while (pcm.remaining() >= frameBytes) {
                                var sum = 0
                                repeat(channels) { sum += pcm.short.toInt() }
                                val mono = (sum / channels).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                                resampleAccumulator += 16_000L
                                if (resampleAccumulator >= sourceRate) {
                                    mono16k.write(mono and 0xFF)
                                    mono16k.write((mono shr 8) and 0xFF)
                                    resampleAccumulator -= sourceRate.toLong()
                                }
                            }
                            val bytes = mono16k.toByteArray()
                            if (bytes.isNotEmpty() && recognizer.acceptWaveForm(bytes, bytes.size)) {
                                completedParts.addAll(parseTimedSegments(recognizer.result))
                            }
                        }
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputEnded = true
                        }
                        decoder.releaseOutputBuffer(outputIndex, false)
                    }
                }
            }
            completedParts.addAll(parseTimedSegments(recognizer.finalResult))
            return completedParts.filter { it.text.isNotBlank() && it.endMs >= it.startMs }.sortedBy { it.startMs }
        } finally {
            try { decoder?.stop() } catch (_: Exception) { }
            try { decoder?.release() } catch (_: Exception) { }
            extractor.release()
            recognizer.close()
        }
    }

    private fun parseTimedSegments(json: String): List<TimedSegment> {
        return try {
            val root = JSONObject(json)
            val words = root.optJSONArray("result") ?: JSONArray()
            val phrase = StringBuilder()
            var start = -1.0
            var end = -1.0
            for (i in 0 until words.length()) {
                val word = words.optJSONObject(i) ?: continue
                val token = word.optString("word", "").trim()
                if (token.isEmpty()) continue
                if (phrase.isEmpty()) start = word.optDouble("start", -1.0)
                if (phrase.isNotEmpty()) phrase.append(' ')
                phrase.append(token)
                end = word.optDouble("end", -1.0)
            }
            if (phrase.isEmpty()) emptyList() else {
                val valid = start >= 0.0 && end >= start
                listOf(TimedSegment(phrase.toString(), if (valid) (start * 1000).toLong() else 0L, if (valid) (end * 1000).toLong() else 0L))
            }
        } catch (_: Exception) { emptyList() }
    }
}
