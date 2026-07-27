# TranslateHub Android SDK

Over-the-air localization for Android apps. Fetch, cache, and serve translations from the TranslateHub platform — no app update required.

![API 21+](https://img.shields.io/badge/API-21%2B-blue) ![Kotlin 1.8+](https://img.shields.io/badge/Kotlin-1.8%2B-purple) ![Gradle 8+](https://img.shields.io/badge/Gradle-8%2B-brightgreen)

---

## Requirements

| Requirement | Version |
|---|---|
| Android minSdk | 21 |
| Kotlin | 1.8+ |
| Gradle | 8+ |

---

## Installation

### 1. Add the JitPack repository

```groovy
// settings.gradle
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven { url 'https://jitpack.io' }
    }
}
```

### 2. Add the SDK dependency

```groovy
// app/build.gradle
dependencies {
    implementation 'com.github.translate-hub:android_sdk:1.0.3'
}
```

---

## Setup

### Add permissions and assets

Add the `INTERNET` permission to your manifest, then place `translations.json` in `app/src/main/assets/`.

```xml
<!-- AndroidManifest.xml -->
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <uses-permission android:name="android.permission.INTERNET"/>
    <application ... />
</manifest>
```

> **Note** Asset path: `app/src/main/assets/translations.json` — create the `assets/` directory if it doesn't exist.

---

## Usage

### 1. Initialize the SDK

Call `initialize` in your `Application` class or main `Activity`. The completion lambda is dispatched on the main thread.

```kotlin
// MyApplication.kt
import com.translatehub.sdk.TranslateHub
import com.translatehub.sdk.TranslateHubConfig

class MyApplication : Application() {

    override fun onCreate() {
        super.onCreate()

        val config = TranslateHubConfig(apiKey = "YOUR_API_KEY")
        TranslateHub.shared.initialize(
            context    = applicationContext,
            config     = config,
            completion = {
                // Called on main thread — refresh your UI here
            }
        )
    }
}
```

**All config options:**

```kotlin
val config = TranslateHubConfig(
    apiKey       = "YOUR_API_KEY",
    fallbackFile = "translations",  // asset name, no .json
    offline      = false            // true = skip network entirely
)
```

### 2. Translate strings

Import the `translate` extension property. Returns the value for the current language, or `null` if the key is not found.

```kotlin
// MainFragment.kt
import com.translatehub.sdk.translate

val title    = "title".translate ?: "Hello!"
val subtitle = "subtitle".translate ?: "Your app, in every language"

binding.titleText.text    = title
binding.subtitleText.text = subtitle
```

### 3. Switch languages

```kotlin
// LanguageViewModel.kt
val hub = TranslateHub.shared

val languages = hub.translation?.languages ?: emptyList()
val current   = hub.current  // THLanguageItem?

hub.pickLanguage("fr")
refreshUI()
```

### 4. Offline mode

```kotlin
val config = TranslateHubConfig(
    apiKey       = "YOUR_API_KEY",
    fallbackFile = "translations",
    offline      = true
)
```

---

## Translations file format

All three SDKs (iOS, Android, Flutter) read the same JSON structure. The `languages` array defines available languages; each language code is a top-level key mapping translation keys to their values.

```json
{
  "languages": [
    { "code": "en", "name": "English", "direction": "ltr" },
    { "code": "fr", "name": "French",  "direction": "ltr" },
    { "code": "he", "name": "Hebrew",  "direction": "rtl" }
  ],
  "en": {
    "title":           "Hello, World!",
    "subtitle":        "Your app, in every language",
    "primaryButton":   "Get Started",
    "secondaryButton": "View Docs",
    "selectLanguage":  "Select Language",
    "done":            "Done"
  },
  "fr": {
    "title":           "Bonjour le monde!",
    "subtitle":        "Votre app, dans toutes les langues",
    "primaryButton":   "Commencer",
    "secondaryButton": "Voir la doc",
    "selectLanguage":  "Choisir la langue",
    "done":            "Terminé"
  },
  "he": {
    "title":           "שלום, עולם!",
    "subtitle":        "האפליקציה שלך, בכל שפה",
    "primaryButton":   "התחל",
    "secondaryButton": "צפה במסמכים",
    "selectLanguage":  "בחר שפה",
    "done":            "סיים"
  }
}
```

> **Caching** The SDK caches the server response locally and refreshes it every 3 days. The cached file and the bundled fallback share the same JSON structure.

---

## License

Copyright © 2026 TranslateHub. All rights reserved.
