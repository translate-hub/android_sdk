package com.translatehub.sdk

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlin.concurrent.thread

data class THLanguageItem(
    val direction: String,
    val code: String,
    val name: String
)

data class Translation(
    val languages: List<THLanguageItem>,
    val translationsByCode: Map<String, Map<String, String>>
) {
    companion object {
        fun fromJson(jsonString: String): Translation? {
            return try {
                val root = JSONObject(jsonString)
                val languages = mutableListOf<THLanguageItem>()
                val byCode = mutableMapOf<String, Map<String, String>>()

                if (root.has("languages")) {
                    val arr = root.getJSONArray("languages")
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        languages.add(
                            THLanguageItem(
                                direction = obj.getString("direction"),
                                code = obj.getString("code"),
                                name = obj.getString("name")
                            )
                        )
                    }
                }

                val keys = root.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    if (key == "languages") continue
                    try {
                        val langObj = root.getJSONObject(key)
                        val map = mutableMapOf<String, String>()
                        val tKeys = langObj.keys()
                        while (tKeys.hasNext()) {
                            val tk = tKeys.next()
                            map[tk] = langObj.getString(tk)
                        }
                        byCode[key] = map
                    } catch (_: Exception) {}
                }

                if (languages.isEmpty()) null else Translation(languages, byCode)
            } catch (_: Exception) { null }
        }
    }
}

/**
 * Initialisation parameters for the TranslateHub SDK.
 *
 * Only [apiKey] is required — the SDK calls the backend to validate it,
 * track the MAU check-in, and receive a short-lived signed Storage URL.
 * No ownerId or download token is ever embedded in the app binary.
 */
data class TranslateHubConfig(
    val apiKey: String,
    val fallbackFile: String? = null,
    val offline: Boolean = false
)

/**
 * Single Cloud Function call per 3-day cache cycle:
 *  1. Validates [apiKey] and records the MAU check-in server-side.
 *  2. Returns a 15-minute signed Storage URL.
 *  3. SDK fetches the JSON and caches it locally for 3 days.
 *
 * Call [initialize] once in Application.onCreate or your first Activity/Fragment.
 */
class TranslateHub private constructor() {

    companion object {
        val shared = TranslateHub()
        private const val CHECK_IN_URL =
            "https://us-central1-translationhub-d60f6.cloudfunctions.net/syncTranslationsSDK"
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    private val storageKey   = "THub.Translation.Storage"
    private val lastSyncKey  = "THub.Translation.LastSync"
    private val languageKey  = "THub.Translation.Language"
    private val mauUserIdKey = "THub.MAU.UserId"

    private val cacheLifetimeMs = 3 * 24 * 60 * 60 * 1000L

    private var currentLangCode = "en"
    private lateinit var prefs: SharedPreferences
    private lateinit var appContext: Context

    var translation: Translation? = null
        private set

    val current: THLanguageItem?
        get() = translation?.languages?.firstOrNull { it.code == currentLangCode }

    fun pickLanguage(code: String) {
        currentLangCode = code
        if (::prefs.isInitialized) prefs.edit().putString(languageKey, code).apply()
    }

    // -------------------------------------------------------------------------
    // Initialize
    // -------------------------------------------------------------------------

    fun initialize(context: Context, config: TranslateHubConfig, completion: () -> Unit) {
        appContext = context.applicationContext
        prefs = appContext.getSharedPreferences("translatehub_prefs", Context.MODE_PRIVATE)

        if (config.offline) {
            loadFallback(config.fallbackFile)
            resolveLanguage()
            mainHandler.post(completion)
            return
        }

        val lastSync = prefs.getLong(lastSyncKey, 0L)
        val isCacheFresh = lastSync > 0
            && System.currentTimeMillis() - lastSync < cacheLifetimeMs
            && prefs.contains(storageKey)

        if (isCacheFresh) {
            extractTranslation()
            resolveLanguage()
            mainHandler.post(completion)
            return
        }

        checkIn(config, completion)
    }

    // -------------------------------------------------------------------------
    // Check-in + signed URL
    // -------------------------------------------------------------------------

    private fun checkIn(config: TranslateHubConfig, completion: () -> Unit) {
        thread {
            try {
                val deviceId = getMauUserId()
                val connection = URL(CHECK_IN_URL).openConnection() as HttpURLConnection
                connection.apply {
                    requestMethod = "GET"
                    setRequestProperty("X-API-Key", config.apiKey)
                    setRequestProperty("X-Device-ID", deviceId)
                    connectTimeout = 15_000
                    readTimeout = 15_000
                }

                val status = connection.responseCode
                if (status == HttpURLConnection.HTTP_OK) {
                    val responseBody = BufferedReader(InputStreamReader(connection.inputStream))
                        .use { it.readText() }
                    connection.disconnect()
                    val decoded = Translation.fromJson(responseBody)
                    if (decoded != null) {
                        translation = decoded
                        prefs.edit()
                            .putString(storageKey, responseBody)
                            .putLong(lastSyncKey, System.currentTimeMillis())
                            .apply()
                        resolveLanguage()
                        mainHandler.post(completion)
                        return@thread
                    }
                } else {
                    connection.disconnect()
                }
            } catch (_: Exception) {}

            fallbackAndComplete(config.fallbackFile, completion)
        }
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private fun fallbackAndComplete(fallbackFile: String?, completion: () -> Unit) {
        extractTranslation()
        if (translation == null) loadFallback(fallbackFile)
        resolveLanguage()
        mainHandler.post(completion)
    }

    private fun resolveLanguage() {
        val codes = translation?.languages?.map { it.code }?.toSet() ?: return
        val saved = if (::prefs.isInitialized) prefs.getString(languageKey, null) else null
        if (saved != null && codes.contains(saved)) { currentLangCode = saved; return }
        val deviceCode = java.util.Locale.getDefault().language
        currentLangCode = if (codes.contains(deviceCode)) deviceCode else "en"
    }

    private fun extractTranslation() {
        if (!::prefs.isInitialized) return
        val json = prefs.getString(storageKey, null) ?: return
        val decoded = Translation.fromJson(json)
        translation = decoded
        if (decoded == null) prefs.edit().remove(storageKey).apply()
    }

    private fun loadFallback(fileName: String?) {
        if (!::appContext.isInitialized) return
        val name = fileName ?: "translations"
        try {
            val json = appContext.assets.open("$name.json").bufferedReader().use { it.readText() }
            translation = Translation.fromJson(json)
        } catch (_: Exception) {}
    }

    private fun getMauUserId(): String {
        prefs.getString(mauUserIdKey, null)?.let { return it }
        val id = UUID.randomUUID().toString()
        prefs.edit().putString(mauUserIdKey, id).apply()
        return id
    }
}

val String.translate: String?
    get() {
        val code = TranslateHub.shared.current?.code ?: return null
        return TranslateHub.shared.translation?.translationsByCode?.get(code)?.get(this)
    }
