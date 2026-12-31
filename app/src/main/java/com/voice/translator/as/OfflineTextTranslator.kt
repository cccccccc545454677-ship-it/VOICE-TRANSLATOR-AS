package com.voice.translator.app

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import com.google.mlkit.nl.translate.TranslateLanguage

class OfflineTextTranslator {
    private var translator: Translator? = null

    // Languages supported by the on-device ML Kit translation models.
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

    /**
     * Translates long videos' transcripts in safe-sized pieces, in order.
     * This avoids sending a very large transcript as one ML Kit request.
     */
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
        if (text.isBlank() || source == target) {
            callback(Result.success(text))
            return
        }

        translator?.close()
        val current = Translation.getClient(
            TranslatorOptions.Builder()
                .setSourceLanguage(source)
                .setTargetLanguage(target)
                .build()
        )
        translator = current

        current.downloadModelIfNeeded(DownloadConditions.Builder().build())
            .addOnSuccessListener {
                val chunks = splitForTranslation(text, 2800)
                val translated = StringBuilder()
                fun translateNext(index: Int) {
                    if (index >= chunks.size) {
                        callback(Result.success(translated.toString()))
                        return
                    }
                    current.translate(chunks[index])
                        .addOnSuccessListener { part ->
                            if (translated.isNotEmpty()) translated.append("\n")
                            translated.append(part)
                            translateNext(index + 1)
                        }
                        .addOnFailureListener { error ->
                            callback(Result.failure(error))
                        }
                }
                translateNext(0)
            }
            .addOnFailureListener { callback(Result.failure(it)) }
    }

    private fun splitForTranslation(text: String, maxChars: Int): List<String> {
        val result = mutableListOf<String>()
        var remaining = text.trim()
        while (remaining.length > maxChars) {
            var cut = remaining.lastIndexOf("\n", maxChars)
            if (cut < maxChars / 2) cut = remaining.lastIndexOf(". ", maxChars)
            if (cut < maxChars / 2) cut = remaining.lastIndexOf(' ', maxChars)
            if (cut <= 0) cut = maxChars
            val piece = remaining.substring(0, cut).trim()
            if (piece.isNotEmpty()) result.add(piece)
            remaining = remaining.substring(cut).trim()
        }
        if (remaining.isNotEmpty()) result.add(remaining)
        return result
    }

    fun close() {
        translator?.close()
        translator = null
    }
}
