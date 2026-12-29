package com.voice.translator.as

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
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
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                TranslatorHome(
                    onVideoSelected = { uri -> selectedVideoName(uri) },
                    onExtractAudio = { uri -> extractAudio(uri) }
                )
            }
        }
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
    "Italiano", "Nederlands", "বাংলা", "ไทย", "Tiếng Việt", "Bahasa Indonesia"
)

@Composable
private fun TranslatorHome(
    onVideoSelected: (Uri) -> String,
    onExtractAudio: (Uri) -> File
) {
    var selectedVideo by remember { mutableStateOf<String?>(null) }
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var audioResult by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf("برای شروع، یک ویدئو انتخاب کنید.") }
    var working by remember { mutableStateOf(false) }
    var sourceLanguage by remember { mutableStateOf("English") }
    var targetLanguage by remember { mutableStateOf("فارسی") }
    var voice by remember { mutableStateOf("زن") }
    var style by remember { mutableStateOf("طبیعی") }
    var speed by remember { mutableFloatStateOf(1f) }
    var volume by remember { mutableFloatStateOf(1f) }
    var originalVolume by remember { mutableFloatStateOf(0.25f) }
    var recognitionMode by remember { mutableStateOf("آنلاین") }
    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            selectedUri = uri
            selectedVideo = onVideoSelected(uri)
            audioResult = null
            status = "ویدئو انتخاب شد. برای استخراج صدا، دکمه مرحله ۲ را بزنید."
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
                Text("زبان‌های بیشتر در فهرست اولیه اضافه شده‌اند؛ پشتیبانی واقعی هر زبان به موتور تشخیص، ترجمه و صدا وابسته است.",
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

            audioResult?.let {
                Spacer(Modifier.height(5.dp))
                Text("صدای استخراج‌شده آماده است (فایل موقت برنامه).", color = Color(0xFF72D6B1), fontSize = 11.sp)
            }
            Spacer(Modifier.height(8.dp))
            Text(status, color = Color(0xFF9DB7D3), fontSize = 12.sp)

            Spacer(Modifier.height(18.dp))
            Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(16.dp)).padding(15.dp)) {
                Text("روش تشخیص گفتار فیلم", color = Pale, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text("روش انتخاب‌شده: $recognitionMode", color = Color(0xFF72D6B1), fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { recognitionMode = "آنلاین" }) {
                        Text("آنلاین (انتخاب‌شده)", color = Pale)
                    }
                    OutlinedButton(onClick = { recognitionMode = "آفلاین" }) {
                        Text("آفلاین", color = Pale)
                    }
                }
                Text(
                    "برای تشخیص آنلاین واقعی، باید سرویس گفتار به متن و کلید دسترسی امن در سرور متصل شود. هنوز هیچ صدایی به سرویس اینترنتی ارسال نمی‌شود.",
                    color = Color(0xFFFFC979), fontSize = 11.sp
                )
            }

            Spacer(Modifier.height(18.dp))
            Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(16.dp)).padding(15.dp)) {
                Text("تنظیمات دوبله", color = Pale, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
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
                SliderSetting("سرعت صدا: ${"%.1f".format(speed)}×", speed, { speed = it }, 0.5f, 2f)
                SliderSetting("بلندی صدای دوبله: ${(volume * 100).toInt()}٪", volume, { volume = it }, 0f, 1f)
                SliderSetting("صدای اصلی فیلم: ${(originalVolume * 100).toInt()}٪", originalVolume, { originalVolume = it }, 0f, 1f)
            }

            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = { status = "ترجمه زنده هنوز فعال نیست؛ اندروید اجازه ضبط صدای همه برنامه‌ها را به‌صورت عمومی نمی‌دهد." },
                modifier = Modifier.fillMaxWidth().height(50.dp)
            ) { Text("۱۰. ترجمه هم‌زمان هنگام پخش", color = Pale) }
            Text("مراحل ۳ تا ۶ (تشخیص گفتار، ترجمه و ساخت دوبله) به موتورهای هوش مصنوعی و سرویس گفتار نیاز دارند و هنوز متصل نشده‌اند.",
                color = Color(0xFFFFC979), fontSize = 11.sp, modifier = Modifier.padding(top = 10.dp))
            Text("تنظیمات بالا فعلاً رابط کاربری هستند و تا اتصال موتور تبدیل متن به گفتار، روی صدای خروجی اثر نمی‌گذارند.",
                color = Color(0xFF7894B2), fontSize = 10.sp, modifier = Modifier.padding(top = 5.dp))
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
