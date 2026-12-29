package com.voice.translator.as

import com.google.mlkit.nl.translate.DownloadConditions
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import com.google.mlkit.nl.translate.TranslateLanguage

class OfflineTextTranslator {
    private var translator: Translator? = null

    fun translateEnglishToPersian(text: String, callback: (Result<String>) -> Unit) {
        val options = TranslatorOptions.Builder()
            .setSourceLanguage(TranslateLanguage.ENGLISH)
            .setTargetLanguage(TranslateLanguage.PERSIAN)
            .build()
        translator?.close()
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
