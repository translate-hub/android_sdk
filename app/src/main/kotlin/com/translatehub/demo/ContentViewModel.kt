package com.translatehub.demo

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import com.translatehub.sdk.TranslateHub
import com.translatehub.sdk.TranslateHubConfig
import com.translatehub.sdk.translate

class ContentViewModel(application: Application) : AndroidViewModel(application) {
    private val thub = TranslateHub.shared

    var greeting by mutableStateOf("Hello, world!")
        private set

    var isLanguagePickerPresented by mutableStateOf(false)
        private set

    init {
        val config = TranslateHubConfig(
            ownerId = "YOUR_OWNER_ID",   // replace with value from TranslateHub dashboard
            token   = "YOUR_TOKEN"        // replace with value from TranslateHub dashboard
        )
        thub.initialize(getApplication(), config) {
            greeting = TranslateHubKeys.EXAMPLE.translate ?: "Hello, world!"
        }
    }

    fun selectLanguage(code: String) {
        thub.pickLanguage(code)
        greeting = TranslateHubKeys.EXAMPLE.translate ?: "Hello, world!"
    }

    fun showLanguagePicker() { isLanguagePickerPresented = true }
    fun hideLanguagePicker() { isLanguagePickerPresented = false }

    fun getAvailableLanguages() = thub.translation?.languages
    fun getCurrentLanguageCode() = thub.current?.code
}
