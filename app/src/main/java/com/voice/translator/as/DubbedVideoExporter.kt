package com.voice.translator.as

import android.content.Context
import android.content.ContentValues
import android.provider.MediaStore
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Environment
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Encodes a PCM16 WAV narration to AAC, then muxes it with the original
 * video track. The original audio track is intentionally omitted.
 */
object DubbedVideoExporter {
    private data class WavInfo(
        val dataOffset: Long,
        val dataSize: Long,
        val sampleRate: Int,
        val channels: Int
    )

    fun export(context: Context, videoUri: android.net.Uri, wavFile: File): File {
        require(wavFile.exists() && wavFile.length() > 44L) {
            "فایل صدای دوبله پیدا نشد یا خالی است."
        }
        val folder = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir
        if (!folder.exists()) folder.mkdirs()
        val audioFile = File(context.cacheDir, "dub_audio_${System.currentTimeMillis()}.m4a")
        val outputFile = File(folder, "Dubbed_${System.currentTimeMillis()}.mp4")
        try {
            encodeWavToAac(wavFile, audioFile)
            muxVideoAndDub(context, videoUri, audioFile, outputFile)
            copyToGallery(context, outputFile)
            return outputFile
        } catch (e: Exception) {
            outputFile.delete()
            throw e
        } finally {
            audioFile.delete()
        }
    }

    private fun copyToGallery(context: Context, source: File) {
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, source.name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/VoiceTranslatorAS")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("ذخیره ویدئو در گالری انجام نشد.")
        try {
            resolver.openOutputStream(uri)?.use { output ->
                source.inputStream().use { input -> input.copyTo(output) }
            } ?: throw IllegalStateException("مسیر ذخیره ویدئو در دسترس نیست.")
            val done = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }
    private fun readWavInfo(file: File): WavInfo {
        RandomAccessFile(file, "r").use { raf ->
            val header = ByteArray(12)
            raf.readFully(header)
            require(String(header, 0, 4, Charsets.US_ASCII) == "RIFF" &&
                String(header, 8, 4, Charsets.US_ASCII) == "WAVE") {
                "قالب صدای دوبله WAV معتبر نیست."
            }
            var sampleRate = 0
            var channels = 0
            var pcm16 = false
            var dataOffset = -1L
            var dataSize = 0L
            while (raf.filePointer + 8 <= raf.length()) {
                val idBytes = ByteArray(4)
                raf.readFully(idBytes)
                val sizeBytes = ByteArray(4)
                raf.readFully(sizeBytes)
                val id = String(idBytes, Charsets.US_ASCII)
                val size = (sizeBytes[0].toLong() and 255) or
                    ((sizeBytes[1].toLong() and 255) shl 8) or
                    ((sizeBytes[2].toLong() and 255) shl 16) or
                    ((sizeBytes[3].toLong() and 255) shl 24)
                val chunkStart = raf.filePointer
                if (id == "fmt ") {
                    require(size >= 16)
                    val fmt = ByteArray(16)
                    raf.readFully(fmt)
                    val b = ByteBuffer.wrap(fmt).order(ByteOrder.LITTLE_ENDIAN)
                    val formatCode = b.short.toInt() and 0xffff
                    channels = b.short.toInt() and 0xffff
                    sampleRate = b.int
                    b.int
                    b.short
                    val bits = b.short.toInt() and 0xffff
                    pcm16 = formatCode == 1 && bits == 16
                } else if (id == "data") {
                    dataOffset = chunkStart
                    dataSize = size
                    break
                }
                raf.seek(chunkStart + size + (size and 1L))
            }
            require(pcm16 && sampleRate > 0 && channels in 1..2 && dataOffset >= 0L) {
                "فایل دوبله باید صدای PCM شانزده‌بیتی تک‌کاناله یا دوکاناله باشد."
            }
            return WavInfo(dataOffset, minOf(dataSize, raf.length() - dataOffset), sampleRate, channels)
        }
    }

    private fun encodeWavToAac(wav: File, output: File) {
        val info = readWavInfo(wav)
        val encoder = MediaCodec.createEncoderByType("audio/mp4a-latm")
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var audioTrack = -1
        try {
            val format = MediaFormat.createAudioFormat("audio/mp4a-latm", info.sampleRate, info.channels)
            format.setInteger(MediaFormat.KEY_AAC_PROFILE, android.media.MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            format.setInteger(MediaFormat.KEY_BIT_RATE, 128000)
            format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()
            muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            RandomAccessFile(wav, "r").use { raf ->
                raf.seek(info.dataOffset)
                var remaining = info.dataSize
                var inputEnded = false
                var outputEnded = false
                var samplesQueued = 0L
                val bufferInfo = MediaCodec.BufferInfo()
                while (!outputEnded) {
                    if (!inputEnded) {
                        val inputIndex = encoder.dequeueInputBuffer(10000)
                        if (inputIndex >= 0) {
                            val input = encoder.getInputBuffer(inputIndex)
                                ?: throw IllegalStateException("ورودی رمزگذار صدا در دسترس نیست.")
                            input.clear()
                            val read = if (remaining > 0L) {
                                val count = minOf(input.remaining().toLong(), remaining).toInt()
                                val bytes = ByteArray(count)
                                val actual = raf.read(bytes)
                                if (actual > 0) input.put(bytes, 0, actual)
                                actual
                            } else -1
                            if (read <= 0) {
                                encoder.queueInputBuffer(inputIndex, 0, 0,
                                    samplesQueued * 1_000_000L / info.sampleRate,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputEnded = true
                            } else {
                                remaining -= read.toLong()
                                val frameBytes = info.channels * 2
                                val aligned = read - (read % frameBytes)
                                if (aligned == 0) {
                                    encoder.queueInputBuffer(inputIndex, 0, 0, 0L, 0)
                                } else {
                                    val pts = samplesQueued * 1_000_000L / info.sampleRate
                                    encoder.queueInputBuffer(inputIndex, 0, aligned, pts, 0)
                                    samplesQueued += aligned / frameBytes
                                    if (aligned < read) raf.seek(raf.filePointer - (read - aligned))
                                }
                            }
                        }
                    }
                    val outIndex = encoder.dequeueOutputBuffer(bufferInfo, 10000)
                    when {
                        outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            audioTrack = muxer.addTrack(encoder.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                        outIndex >= 0 -> {
                            val out = encoder.getOutputBuffer(outIndex)
                            if (out != null && bufferInfo.size > 0) {
                                if (!muxerStarted) throw IllegalStateException("قالب صدای AAC آماده نشد.")
                                out.position(bufferInfo.offset)
                                out.limit(bufferInfo.offset + bufferInfo.size)
                                muxer.writeSampleData(audioTrack, out, bufferInfo)
                            }
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                outputEnded = true
                            }
                            encoder.releaseOutputBuffer(outIndex, false)
                        }
                    }
                }
            }
        } finally {
            try { encoder.stop() } catch (_: Exception) { }
            encoder.release()
            if (muxerStarted) try { muxer?.stop() } catch (_: Exception) { }
            muxer?.release()
        }
    }

    private fun muxVideoAndDub(context: Context, videoUri: android.net.Uri, audioFile: File, output: File) {
        val videoExtractor = MediaExtractor()
        val audioExtractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var started = false
        try {
            videoExtractor.setDataSource(context, videoUri, null)
            audioExtractor.setDataSource(audioFile.absolutePath)
            var videoSource = -1
            var videoFormat: MediaFormat? = null
            for (i in 0 until videoExtractor.trackCount) {
                val candidate = videoExtractor.getTrackFormat(i)
                val mime = candidate.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/")) {
                    videoSource = i
                    videoFormat = candidate
                    break
                }
            }
            require(videoSource >= 0 && videoFormat != null) {
                "مسیر تصویر ویدئو پیدا نشد."
            }
            var audioSource = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until audioExtractor.trackCount) {
                val candidate = audioExtractor.getTrackFormat(i)
                if (candidate.getString(MediaFormat.KEY_MIME) == "audio/mp4a-latm") {
                    audioSource = i
                    audioFormat = candidate
                    break
                }
            }
            require(audioSource >= 0 && audioFormat != null) {
                "صدای دوبله AAC ساخته نشد."
            }
            muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val videoOut = muxer.addTrack(videoFormat)
            val audioOut = muxer.addTrack(audioFormat)
            muxer.start()
            started = true

            videoExtractor.selectTrack(videoSource)
            val videoBuffer = ByteBuffer.allocateDirect(2 * 1024 * 1024)
            val videoInfo = MediaCodec.BufferInfo()
            while (true) {
                videoBuffer.clear()
                val size = videoExtractor.readSampleData(videoBuffer, 0)
                if (size < 0) break
                videoInfo.set(0, size, videoExtractor.sampleTime, videoExtractor.sampleFlags)
                muxer.writeSampleData(videoOut, videoBuffer, videoInfo)
                videoExtractor.advance()
            }

            audioExtractor.selectTrack(audioSource)
            val audioBuffer = ByteBuffer.allocateDirect(256 * 1024)
            val audioInfo = MediaCodec.BufferInfo()
            while (true) {
                audioBuffer.clear()
                val size = audioExtractor.readSampleData(audioBuffer, 0)
                if (size < 0) break
                audioInfo.set(0, size, audioExtractor.sampleTime, audioExtractor.sampleFlags)
                muxer.writeSampleData(audioOut, audioBuffer, audioInfo)
                audioExtractor.advance()
            }
        } finally {
            videoExtractor.release()
            audioExtractor.release()
            if (started) try { muxer?.stop() } catch (_: Exception) { }
            muxer?.release()
        }
    }
}
