package com.voice.translator.app
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import com.google.mlkit.nl.translate.TranslateLanguage

class OfflineTextTranslator {
    private var translator: Translator? = null

    // Languages supported by the on-device ML Kit translation models.
    // The UI can contain more languages, but only these are enabled for translation.
    private val languageTags = mapOf(
        "Afrikaans" to "af", "العربية" to "ar", "Беларуская" to "be",
        "Български" to "bg", "বাংলা" to "bn", "Català" to "ca",
        "Čeština" to "cs", "Dansk" to "da", "Deutsch" to "de",
        "Ελληνικά" to "el", "English" to "en", "Esperanto" to "eo",
        "Español" to "es", "Eesti" to "et", "فارسی" to "fa",
        "Suomi" to "fi", "Français" to "fr", "Galego" to "gl",
        "ગુજરાતી" to "gu", "עברית" to "he", "हिन्दी" to "hi",
        "Hrvatski" to "hr", "Magyar" to "hu", "Bahasa Indonesia" to "id",
        "Íslenska" to "is", "Italiano" to "it", "日本語" to "ja",
        "ქართული" to "ka", "ಕನ್ನಡ" to "kn", "한국어" to "ko",
        "Lietuvių" to "lt", "Latviešu" to "lv", "Македонски" to "mk",
        "मराठी" to "mr", "Bahasa Melayu" to "ms", "Nederlands" to "nl",
        "Norsk" to "no", "Polski" to "pl", "Português" to "pt",
        "Română" to "ro", "Русский" to "ru", "Slovenčina" to "sk",
        "Slovenščina" to "sl", "Shqip" to "sq", "Svenska" to "sv",
        "Kiswahili" to "sw", "தமிழ்" to "ta", "తెలుగు" to "te",
        "ไทย" to "th", "Filipino" to "tl", "Türkçe" to "tr",
        "Українська" to "uk", "اردو" to "ur", "Tiếng Việt" to "vi",
        "中文" to "zh"
    )

    fun isSupported(language: String): Boolean = languageTags.containsKey(language)

    fun translate(
        text: String,
        sourceLanguage: String,
        targetLanguage: String,
        callback: (Result<String>) -> Unit
    ) {
        val sourceTag = languageTags[sourceLanguage]
        val targetTag = languageTags[targetLanguage]
        if (sourceTag == null || targetTag == null) {
            callback(Result.failure(IllegalArgumentException(
                "این زبان هنوز مدل ترجمه آفلاین ندارد. یک زبان پشتیبانی‌شده انتخاب کنید."
            )))
            return
        }
        val source = TranslateLanguage.fromLanguageTag(sourceTag)
        val target = TranslateLanguage.fromLanguageTag(targetTag)
        if (source == null || target == null) {
            callback(Result.failure(IllegalArgumentException("کد زبان انتخاب‌شده پشتیبانی نمی‌شود.")))
            return
        }
        if (source == target) {
            callback(Result.success(text))
            return
        }

        translator?.close()
        val options = TranslatorOptions.Builder()
            .setSourceLanguage(source)
            .setTargetLanguage(target)
            .build()
        val current = Translation.getClient(options)
        translator = current
        current.downloadModelIfNeeded(DownloadConditions.Builder().build())
            .addOnSuccessListener {
                current.translate(text)
                    .addOnSuccessListener { callback(Result.success(it)) }
                    .addOnFailureListener { callback(Result.failure(it)) }
            }
            .addOnFailureListener { callback(Result.failure(it)) }
    }

    fun close() {
        translator?.close()
        translator = null
    }
}
