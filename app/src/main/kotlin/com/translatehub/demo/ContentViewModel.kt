package com.translatehub.demo

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import com.translatehub.sdk.THLanguageItem
import com.translatehub.sdk.TranslateHub
import com.translatehub.sdk.TranslateHubConfig
import com.translatehub.sdk.translate

class ContentViewModel(application: Application) : AndroidViewModel(application) {
    private val thub = TranslateHub.shared

    var title           by mutableStateOf("Hello, TranslateHub!")
        private set
    var subtitle        by mutableStateOf("Your app, in every language")
        private set
    var primaryLabel    by mutableStateOf("Get Started")
        private set
    var secondaryLabel  by mutableStateOf("View Docs")
        private set
    var isPickerPresented by mutableStateOf(false)
        private set
    var languages: List<THLanguageItem>? by mutableStateOf(null)
        private set
    var currentLanguageCode: String? by mutableStateOf(null)
        private set

    init {
        val config = TranslateHubConfig(
            apiKey       = "lKYBRNXyKh4xDPiDBHi7eXkAnDaMYgKC",  // replace with the API key from the TranslateHub dashboard
            fallbackFile = "translations"
        )
        thub.initialize(getApplication(), config) { refreshContent() }
    }

    fun selectLanguage(code: String) {
        thub.pickLanguage(code)
        refreshContent()
    }

    fun showPicker() { isPickerPresented = true }
    fun hidePicker() { isPickerPresented = false }

    private fun refreshContent() {
        title               = TranslateHubKeys.TITLE.translate            ?: title
        subtitle            = TranslateHubKeys.SUBTITLE.translate         ?: subtitle
        primaryLabel        = TranslateHubKeys.PRIMARY_BUTTON.translate   ?: primaryLabel
        secondaryLabel      = TranslateHubKeys.SECONDARY_BUTTON.translate ?: secondaryLabel
        languages           = thub.translation?.languages
        currentLanguageCode = thub.current?.code
    }
}
