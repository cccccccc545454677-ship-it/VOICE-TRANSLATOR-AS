package com.voice.translator.as

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import org.vosk.Model
import org.json.JSONObject
import org.vosk.android.StorageService
import java.util.Locale
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.nio.ByteBuffer

private val Navy = Color(0xFF071426)
private val Panel = Color(0xFF10243D)
private val Blue = Color(0xFF168BFF)
private val Pale = Color(0xFFEAF4FF)

class MainActivity : ComponentActivity() {
    private var textToSpeech: TextToSpeech? = null
    private var ttsReady = false
    private var latestDubFile: File? = null
    private var englishModel: Model? = null
    private val offlineTranslator = OfflineTextTranslator()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        textToSpeech = TextToSpeech(this) { result ->
            if (result == TextToSpeech.SUCCESS) {
                val languageResult = textToSpeech?.setLanguage(Locale("fa", "IR"))
                ttsReady = languageResult != TextToSpeech.LANG_MISSING_DATA &&
                    languageResult != TextToSpeech.LANG_NOT_SUPPORTED &&
                    (languageResult ?: TextToSpeech.ERROR) >= TextToSpeech.LANG_AVAILABLE
            }
        }
        setContent {
            MaterialTheme {
                TranslatorHome(
                    onVideoSelected = { uri -> selectedVideoName(uri) },
                    onExtractAudio = { uri -> extractAudio(uri) },
                    onTestPersianVoice = { testPersianVoice() },
                    onLoadEnglishModel = { callback -> loadEnglishModel(callback) },
                    onTranscribeAudio = { file -> transcribeAudio(file) },
                    onTranslateText = { text, source, target, callback -> offlineTranslator.translate(text, source, target, callback) },
                    onCreateDub = { text, speed, voice, style, volume, callback -> createDubAudio(text, speed, voice, style, volume, callback) },
                    onExportDub = { uri, callback -> exportDubbedVideo(uri, callback) }
                )
            }
        }
    }

    private fun loadEnglishModel(callback: (String) -> Unit) {
        if (englishModel != null) {
            callback("موتور تشخیص گفتار انگلیسی آماده است و آفلاین کار می‌کند.")
            return
        }
        StorageService.unpack(
            applicationContext,
            "model-en-us",
            "vosk-model-en-us",
            { model ->
                englishModel = model
                callback("مدل انگلیسی Vosk آماده شد. تشخیص گفتار روی گوشی و بدون اینترنت انجام می‌شود.")
            },
            { error ->
                callback("بارگذاری مدل انگلیسی ناموفق بود: ${error.message ?: "خطای ناشناخته"}")
            }
        )
    }

    private fun transcribeAudio(file: File): String {
        val model = englishModel ?: throw IllegalStateException("ابتدا موتور تشخیص انگلیسی را آماده کنید.")
        return OfflineAudioTranscriber.transcribe(file, model)
    }

    private fun createDubAudio(text: String, speed: Float, voice: String, style: String, volume: Float, callback: (String) -> Unit) {
        val engine = textToSpeech
        if (!ttsReady || engine == null) {
            callback("صدای فارسی گوشی آماده نیست؛ داده گفتار فارسی را نصب کنید.")
            return
        }
        if (text.isBlank()) {
            callback("ابتدا متن ترجمه‌شده را آماده کنید.")
            return
        }
        val persianVoices = engine.voices.orEmpty().filter { it.locale.language == "fa" }
        val requestedVoice = if (voice == "زن") {
            persianVoices.firstOrNull { it.name.contains("female", true) || it.name.contains("woman", true) }
        } else {
            persianVoices.firstOrNull { it.name.contains("male", true) || it.name.contains("man", true) }
        }
        if (requestedVoice != null) engine.voice = requestedVoice
        val cinematic = style == "سینمایی"
        engine.setSpeechRate((speed * if (cinematic) 0.92f else 1f).coerceIn(0.5f, 2.0f))
        engine.setPitch(if (requestedVoice != null) 1.0f else if (voice == "زن") 1.08f else 0.94f)
        val output = File(getExternalFilesDir(null) ?: filesDir, "dub_fa_${System.currentTimeMillis()}.wav")
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                runOnUiThread {
                    latestDubFile = if (output.exists() && output.length() > 44L) output else null
                    callback(if (latestDubFile != null) "فایل دوبله فارسی آماده شد: ${output.name}" else "فایل دوبله ساخته نشد؛ خروجی صوتی خالی است.")
                }
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                runOnUiThread { callback("ساخت فایل دوبله ناموفق بود.") }
            }
            override fun onError(utteranceId: String?, errorCode: Int) {
                runOnUiThread { callback("ساخت فایل دوبله ناموفق بود؛ کد $errorCode") }
            }
        })
        val synthesisParams = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volume.coerceIn(0f, 1f))
            putFloat(TextToSpeech.Engine.KEY_PARAM_PAN, 0f)
        }
        val result = engine.synthesizeToFile(text, synthesisParams, output, "persian_dub_${System.currentTimeMillis()}")
        if (result != TextToSpeech.SUCCESS) callback("موتور گفتار نتوانست فایل دوبله را بسازد.")
    }


    private fun exportDubbedVideo(uri: Uri, callback: (String) -> Unit) {
        val dub = latestDubFile
        if (dub == null || !dub.exists()) {
            callback("ابتدا مرحله ۷ را اجرا کنید تا فایل دوبله ساخته شود.")
            return
        }
        Thread {
            try {
                val result = DubbedVideoExporter.export(this, uri, dub)
                runOnUiThread {
                    callback("ویدئوی دوبله‌شده در گالری گوشی، پوشه Movies/VoiceTranslatorAS ذخیره شد.")
                }
            } catch (e: Exception) {
                runOnUiThread {
                    callback("ساخت ویدئوی نهایی ناموفق بود: ${e.message ?: "خطای ناشناخته"}")
                }
            }
        }.start()
    }

    private fun testPersianVoice(): String {
        val engine = textToSpeech
        if (!ttsReady || engine == null) {
            return "صدای فارسی روی موتور گفتار گوشی در دسترس نیست؛ ممکن است لازم باشد داده صدای فارسی را در تنظیمات گوشی نصب کنید."
        }
        engine.setSpeechRate(1.0f)
        val result = engine.speak(
            "سلام. این یک آزمایش صدای فارسی برای مترجم صوتی هوشمند است.",
            TextToSpeech.QUEUE_FLUSH,
            null,
            "persian_voice_test"
        )
        return if (result == TextToSpeech.SUCCESS) {
            "آزمایش صدای فارسی اجرا شد. این صدا از موتور نصب‌شده روی گوشی پخش می‌شود."
        } else {
            "موتور گفتار گوشی نتوانست صدای آزمایشی را پخش کند."
        }
    }

    override fun onDestroy() {
        textToSpeech?.stop()
        textToSpeech?.shutdown()
        textToSpeech = null
        englishModel?.close()
        englishModel = null
        offlineTranslator.close()
        super.onDestroy()
    }

    private fun selectedVideoName(uri: Uri): String {
        var name = uri.lastPathSegment ?: "ویدئوی انتخاب‌شده"
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (nameIndex >= 0 && cursor.moveToFirst()) name = cursor.getString(nameIndex) ?: name
        }
        return name
    }

    private fun extractAudio(uri: Uri): File {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        val output = File(cacheDir, "audio_${System.currentTimeMillis()}.m4a")
        try {
            extractor.setDataSource(this, uri, null)
            var audioTrack = -1
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrack = i
                    break
                }
            }
            if (audioTrack < 0) throw IllegalArgumentException("این ویدئو صدای قابل استخراج ندارد.")
            extractor.selectTrack(audioTrack)
            muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val outputTrack = muxer.addTrack(extractor.getTrackFormat(audioTrack))
            muxer.start()

            val buffer = ByteBuffer.allocate(1024 * 1024)
            val info = MediaCodec.BufferInfo()
            while (true) {
                buffer.clear()
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                info.offset = 0
                info.size = size
                info.presentationTimeUs = extractor.sampleTime
                info.flags = extractor.sampleFlags
                muxer.writeSampleData(outputTrack, buffer, info)
                extractor.advance()
            }
            muxer.stop()
            return output
        } catch (e: Exception) {
            if (output.exists()) output.delete()
            throw e
        } finally {
            extractor.release()
            try { muxer?.release() } catch (_: Exception) { }
        }
    }
}

private val languages = listOf(
    "فارسی", "English", "العربية", "Türkçe", "Deutsch", "Français", "Español",
    "中文", "日本語", "한국어", "हिन्दी", "اردو", "Русский", "Português",
    "Italiano", "Nederlands", "বাংলা", "ไทย", "Tiếng Việt", "Bahasa Indonesia",
    "עברית", "Ελληνικά", "Polski", "Українська", "Română", "Magyar", "Čeština",
    "Slovenčina", "Български", "Hrvatski", "Српски", "Slovenščina", "Shqip",
    "Македонски", "Հայերեն", "ქართული", "Azərbaycan", "Қазақша", "O‘zbekcha",
    "Кыргызча", "Тоҷикӣ", "Türkmençe", "پښتو", "کوردی", "नेपाली", "मराठी",
    "ગુજરાતી", "ਪੰਜਾਬੀ", "தமிழ்", "తెలుగు", "ಕನ್ನಡ", "മലയാളം", "සිංහල",
    "မြန်မာ", "ខ្មែរ", "ລາວ", "Монгол", "မြန်မာစာ", "Kiswahili", "Afrikaans",
    "አማርኛ", "Yorùbá", "Igbo", "Hausa", "isiZulu", "isiXhosa", "Somali",
    "Malagasy", "ქართული", "Català", "Euskara", "Galego", "Svenska", "Norsk",
    "Dansk", "Suomi", "Íslenska", "Eesti", "Latviešu", "Lietuvių", "Беларуская",
    "Հայերեն", "ქართული", "Bosanski", "മലയാളം", "Filipino", "Bahasa Melayu",
    "မြန်မာ", "ئۇيغۇرچە", "ייִדיש", "Latin", "Esperanto"
)

@Composable
private fun TranslatorHome(
    onVideoSelected: (Uri) -> String,
    onExtractAudio: (Uri) -> File,
    onTestPersianVoice: () -> String,
    onLoadEnglishModel: ((String) -> Unit) -> Unit,
    onTranscribeAudio: (File) -> String,
    onTranslateText: (String, String, String, (Result<String>) -> Unit) -> Unit,
    onCreateDub: (String, Float, String, String, Float, (String) -> Unit) -> Unit,
    onExportDub: (Uri, (String) -> Unit) -> Unit
) {
    var selectedVideo by remember { mutableStateOf<String?>(null) }
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var audioResult by remember { mutableStateOf<String?>(null) }
    var recognizedText by remember { mutableStateOf("") }
    var translatedText by remember { mutableStateOf("") }
    var dubReady by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("برای شروع، یک ویدئو انتخاب کنید.") }
    var working by remember { mutableStateOf(false) }
    var sourceLanguage by remember { mutableStateOf("English") }
    var targetLanguage by remember { mutableStateOf("فارسی") }
    var voice by remember { mutableStateOf("زن") }
    var style by remember { mutableStateOf("طبیعی") }
    var speed by remember { mutableFloatStateOf(1f) }
    var volume by remember { mutableFloatStateOf(1f) }
    var originalVolume by remember { mutableFloatStateOf(0.25f) }
    var recognitionMode by remember { mutableStateOf("آفلاین") }
    var modelReady by remember { mutableStateOf(false) }
    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            selectedUri = uri
            selectedVideo = onVideoSelected(uri)
            audioResult = null
            recognizedText = ""
            translatedText = ""
            dubReady = false
            status = "ویدئو انتخاب شد. ابتدا مدل انگلیسی را آماده کنید، سپس صدای فیلم را استخراج کنید."
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = Navy) {
        Column(
            modifier = Modifier.fillMaxSize().padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(22.dp))
            Text("مترجم صوتی هوشمند", color = Pale, fontSize = 25.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text("ترجمه و دوبله صوتی ویدئوها", color = Color(0xFF9DB7D3), fontSize = 14.sp)
            Spacer(Modifier.height(22.dp))

            Column(
                modifier = Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(18.dp)).padding(16.dp)
            ) {
                Text("زبان اصلی", color = Pale, fontWeight = FontWeight.SemiBold)
                LanguagePicker(sourceLanguage, { sourceLanguage = it })
                Spacer(Modifier.height(10.dp))
                Text("زبان ترجمه", color = Pale, fontWeight = FontWeight.SemiBold)
                LanguagePicker(targetLanguage, { targetLanguage = it })
                Spacer(Modifier.height(8.dp))
                Text("ترجمه آفلاین برای زبان‌های پشتیبانی‌شده در ML Kit فعال است. تشخیص گفتار این نسخه فعلاً فقط انگلیسی است؛ زبان‌های دیگر پس از افزودن مدل گفتار مربوطه فعال می‌شوند.",
                    color = Color(0xFF9DB7D3), fontSize = 11.sp)
            }

            Spacer(Modifier.height(18.dp))
            Button(
                onClick = { videoPicker.launch(arrayOf("video/*")) },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(13.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Blue)
            ) { Text("انتخاب فایل ویدئو", fontSize = 16.sp, fontWeight = FontWeight.Bold) }

            selectedVideo?.let {
                Spacer(Modifier.height(8.dp))
                Text("فایل: $it", color = Pale, fontSize = 12.sp)
            }

            Spacer(Modifier.height(10.dp))
            Button(
                enabled = selectedUri != null && !working,
                onClick = {
                    val uri = selectedUri ?: return@Button
                    working = true
                    status = "در حال استخراج صدای ویدئو..."
                    Thread {
                        try {
                            val file = onExtractAudio(uri)
                            android.os.Handler(android.os.Looper.getMainLooper()).post {
                                audioResult = file.absolutePath
                                status = "استخراج صدا با موفقیت انجام شد. فایل در حافظه موقت برنامه ذخیره شد."
                                working = false
                            }
                        } catch (e: Exception) {
                            android.os.Handler(android.os.Looper.getMainLooper()).post {
                                status = "خطا در استخراج صدا: ${e.message ?: "فرمت پشتیبانی نمی‌شود"}"
                                working = false
                            }
                        }
                    }.start()
                },
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(13.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF176B55))
            ) { Text(if (working) "در حال پردازش..." else "۲. استخراج صدای فیلم", color = Pale) }

            audioResult?.let { audioPath ->
                Spacer(Modifier.height(5.dp))
                Text("صدای استخراج‌شده آماده است (فایل موقت برنامه).", color = Color(0xFF72D6B1), fontSize = 11.sp)
                OutlinedButton(
                    enabled = modelReady && !working,
                    onClick = {
                        working = true
                        status = "در حال تبدیل گفتار انگلیسی به متن آفلاین..."
                        Thread {
                            try {
                                val transcript = onTranscribeAudio(File(audioPath))
                                android.os.Handler(android.os.Looper.getMainLooper()).post {
                                    recognizedText = transcript
                                    translatedText = ""
                                    status = if (transcript.isBlank()) "گفتار قابل تشخیصی پیدا نشد." else "متن انگلیسی آماده ترجمه است."
                                    working = false
                                }
                            } catch (e: Exception) {
                                android.os.Handler(android.os.Looper.getMainLooper()).post {
                                    status = "خطا در تشخیص گفتار: ${e.message ?: "خطای ناشناخته"}"
                                    working = false
                                }
                            }
                        }.start()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("۵. تبدیل گفتار فیلم به متن", color = Pale) }
                if (recognizedText.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text("متن انگلیسی: $recognizedText", color = Pale, fontSize = 12.sp)
                    OutlinedButton(
                        enabled = !working,
                        onClick = {
                            working = true
                            status = "در حال آماده‌سازی مدل ترجمه..."
                            onTranslateText(recognizedText, sourceLanguage, targetLanguage) { result ->
                                result.onSuccess {
                                    translatedText = it
                                    status = "مرحله ۶ انجام شد؛ ترجمه آماده است."
                                }.onFailure {
                                    status = "ترجمه ناموفق بود: ${it.message ?: "خطای ناشناخته"}"
                                }
                                working = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("۶. ترجمه آفلاین انگلیسی به فارسی", color = Pale) }
                    if (translatedText.isNotBlank()) {
                        Text("ترجمه فارسی: $translatedText", color = Color(0xFF72D6B1), fontSize = 13.sp)
                    }
                    if (translatedText.isNotBlank()) {
                        OutlinedButton(
                            enabled = !working,
                            onClick = {
                                working = true
                                status = "در حال ساخت فایل صوتی دوبله فارسی..."
                                onCreateDub(translatedText, speed, voice, style, volume) { message ->
                                    status = message
                                    dubReady = message.startsWith("فایل دوبله فارسی آماده شد")
                                    working = false
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("۷. ساخت فایل دوبله فارسی", color = Pale) }
                    }
                    OutlinedButton(
                        enabled = selectedUri != null && modelReady && !working,
                        onClick = {
                            val videoUri = selectedUri ?: return@OutlinedButton
                            working = true
                            status = "۸. در حال ترجمه گفتار فایل ویدئویی..."
                            Thread {
                                try {
                                    val audioFile = onExtractAudio(videoUri)
                                    val transcript = onTranscribeAudio(audioFile)
                                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                                        if (transcript.isBlank()) {
                                            status = "گفتار قابل تشخیصی در ویدئو پیدا نشد."
                                            working = false
                                        } else {
                                            recognizedText = transcript
                                            onTranslateText(transcript, sourceLanguage, targetLanguage) { result ->
                                                result.onSuccess { translated ->
                                                    translatedText = translated
                                                    onCreateDub(translated, speed, voice, style, volume) { dubMessage ->
                                                        if (dubMessage.startsWith("فایل دوبله فارسی آماده شد")) {
                                                            onExportDub(videoUri) { exportMessage ->
                                                                status = exportMessage
                                                                dubReady = exportMessage.startsWith("ویدئوی دوبله‌شده ذخیره شد")
                                                                working = false
                                                            }
                                                        } else { status = dubMessage; working = false }
                                                    }
                                                }.onFailure { status = "ترجمه ناموفق بود: ${it.message ?: "خطای ناشناخته"}"; working = false }
                                            }
                                        }
                                    }
                                } catch (e: Exception) {
                                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                                        status = "ترجمه فایل ویدئویی ناموفق بود: ${e.message ?: "خطای ناشناخته"}"
                                        working = false
                                    }
                                }
                            }.start()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("۸. ترجمه کامل فایل ویدئویی", color = Pale) }

                        if (dubReady && selectedUri != null) {
                            OutlinedButton(
                                enabled = !working,
                                onClick = {
                                    working = true
                                    status = "در حال ساخت و ذخیره ویدئوی دوبله‌شده..."
                                    onExportDub(selectedUri!!) { message ->
                                        status = message
                                        working = false
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("۹. ساخت و ذخیره ویدئوی دوبله‌شده", color = Pale) }
                        }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(status, color = Color(0xFF9DB7D3), fontSize = 12.sp)

            Spacer(Modifier.height(18.dp))
            Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(16.dp)).padding(15.dp)) {
                Text("روش تشخیص گفتار فیلم", color = Pale, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text("حالت برنامه: آفلاین", color = Color(0xFF72D6B1), fontSize = 13.sp)
                OutlinedButton(
                    enabled = !working,
                    onClick = {
                        working = true
                        status = "در حال آماده‌سازی مدل گفتار انگلیسی..."
                        onLoadEnglishModel { message ->
                            status = message
                            modelReady = message.startsWith("مدل انگلیسی Vosk آماده شد") ||
                                message.startsWith("موتور تشخیص گفتار انگلیسی آماده است")
                            working = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("آماده‌سازی موتور تشخیص انگلیسی", color = Pale) }
                Text(
                    "هدف این نسخه، پردازش کامل روی گوشی و بدون اینترنت است. برای فعال‌شدن تشخیص گفتار و ترجمه آفلاین، مدل‌های زبان باید یک‌بار روی گوشی نصب شوند.",
                    color = Color(0xFF9DB7D3), fontSize = 11.sp
                )
                Text(
                    "۱) مدل انگلیسی را آماده کنید؛ ۲) صدای ویدئو را استخراج کنید؛ ۳) مرحله ۵ را بزنید. تشخیص روی صدای خود ویدئو و بدون اینترنت انجام می‌شود.",
                    color = Color(0xFF9DB7D3), fontSize = 11.sp
                )
            }

            Spacer(Modifier.height(18.dp))
            Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(16.dp)).padding(15.dp)) {
                Text("تنظیمات دوبله", color = Pale, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { status = onTestPersianVoice() },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("آزمایش صدای فارسی گوشی", color = Pale) }
                Text("نوع صدا: $voice", color = Pale, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { voice = "زن" }) { Text("صدای زن", color = Pale) }
                    OutlinedButton(onClick = { voice = "مرد" }) { Text("صدای مرد", color = Pale) }
                }
                Text("سبک صدا: $style", color = Pale, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { style = "طبیعی" }) { Text("طبیعی", color = Pale) }
                    OutlinedButton(onClick = { style = "سینمایی" }) { Text("سینمایی", color = Pale) }
                }
                SliderSetting("سرعت صدا: ${"%.1f".format(speed)}×", speed, { speed = it }, 0.5f..2f)
                SliderSetting("بلندی صدای دوبله: ${(volume * 100).toInt()}٪", volume, { volume = it }, 0f..1f)
                Text("صدای اصلی فیلم در خروجی فعلی حذف می‌شود (۰٪)؛ ترکیب و تنظیم مستقل صدای اصلی هنوز پیاده‌سازی نشده است.",
                    color = Color(0xFFFFC979), fontSize = 11.sp)
            }

            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = { status = "ترجمه زنده هنوز فعال نیست؛ اندروید اجازه ضبط صدای همه برنامه‌ها را به‌صورت عمومی نمی‌دهد." },
                modifier = Modifier.fillMaxWidth().height(50.dp)
            ) { Text("۱۰. ترجمه هم‌زمان هنگام پخش", color = Pale) }
            Text("هماهنگی دقیق دوبله با زمان هر جمله هنوز فعال نیست؛ متن فعلی به‌صورت یک فایل صوتی پیوسته ساخته می‌شود. دکمه آزمایش، فقط موتور گفتار نصب‌شده روی گوشی را بررسی می‌کند.",
                color = Color(0xFFFFC979), fontSize = 11.sp, modifier = Modifier.padding(top = 10.dp))
        }
    }
}

@Composable
private fun LanguagePicker(value: String, onSelected: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
            Text(value, color = Pale)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            languages.forEach { language ->
                DropdownMenuItem(text = { Text(language) }, onClick = {
                    onSelected(language)
                    expanded = false
                })
            }
        }
    }
}

@Composable
private fun SliderSetting(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>
) {
    Text(label, color = Pale, fontSize = 12.sp)
    Slider(value = value, onValueChange = onValueChange, valueRange = valueRange)
}
