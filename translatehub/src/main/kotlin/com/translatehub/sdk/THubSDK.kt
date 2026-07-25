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
import java.util.Calendar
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

                Translation(languages, byCode)
            } catch (_: Exception) { null }
        }
    }
}

/**
 * Initialisation parameters from the TranslateHub dashboard.
 *
 * [ownerId] and [token] together identify one customer's published translations
 * file. The Storage bucket is fixed for the deployment and is not exposed here.
 */
data class TranslateHubConfig(
    val ownerId: String,
    val token: String,
    val fallbackFile: String? = null,
    val offline: Boolean = false
)

/**
 * Fetches the translations file published for your project.
 *
 * Call [initialize] once in `Application.onCreate` or your first
 * Activity/Fragment. The SDK builds the Firebase Storage URL internally
 * from [TranslateHubConfig.ownerId] and [TranslateHubConfig.token] — you
 * never construct the URL yourself.
 */
class TranslateHub private constructor() {

    companion object {
        val shared = TranslateHub()
        private const val BUCKET = "translationhub-d60f6.firebasestorage.app"
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    private val storageKey    = "THub.Translation.Storage"
    private val lastSyncKey   = "THub.Translation.LastSync"
    private val etagKey       = "THub.Translation.ETag"
    private val languageKey   = "THub.Translation.Language"
    private val mauUserIdKey  = "THub.MAU.UserId"
    private val mauCheckinKey = "THub.MAU.Checkin"

    private val trackUrl = "https://us-central1-translationhub-d60f6.cloudfunctions.net/trackActiveUser"
    private val cacheLifetimeMs = 3 * 24 * 60 * 60 * 1000L

    private var currentLangCode = "en"
    private lateinit var prefs: SharedPreferences
    private lateinit var appContext: Context

    var translation: Translation? = null
        private set

    /** The currently active language, or null before [initialize] completes. */
    val current: THLanguageItem?
        get() = translation?.languages?.firstOrNull { it.code == currentLangCode }

    /** Switch the active language. The choice is persisted across restarts. */
    fun pickLanguage(code: String) {
        currentLangCode = code
        if (::prefs.isInitialized) prefs.edit().putString(languageKey, code).apply()
    }

    // -------------------------------------------------------------------------
    // Initialize
    // -------------------------------------------------------------------------

    /**
     * Load translations, from cache when still fresh, from the network otherwise.
     *
     * @param context  Any Context — the SDK retains the application context only.
     * @param config   [ownerId] and [token] from the TranslateHub dashboard.
     * @param completion Invoked once translations are ready (may be on a background thread).
     */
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
            checkIn(config.token)
            mainHandler.post(completion)
            return
        }

        fetch(buildUrl(config), config.token, config.fallbackFile, completion)
    }

    // -------------------------------------------------------------------------
    // URL builder
    // -------------------------------------------------------------------------

    private fun buildUrl(config: TranslateHubConfig): String {
        val path = "public_translations/${config.ownerId}/translations.json"
        val encoded = java.net.URLEncoder.encode(path, "UTF-8").replace("+", "%20")
        return "https://firebasestorage.googleapis.com/v0/b/$BUCKET/o/$encoded?alt=media&token=${config.token}"
    }

    // -------------------------------------------------------------------------
    // Network
    // -------------------------------------------------------------------------

    private fun fetch(url: String, token: String, fallbackFile: String?, completion: () -> Unit) {
        thread {
            try {
                val connection = URL(url).openConnection() as HttpURLConnection
                connection.apply {
                    requestMethod = "GET"
                    setRequestProperty("Accept", "application/json")
                    connectTimeout = 30_000
                    readTimeout = 30_000
                }

                val cachedETag = prefs.getString(etagKey, null)
                if (cachedETag != null && prefs.contains(storageKey)) {
                    connection.setRequestProperty("If-None-Match", cachedETag)
                }

                when (connection.responseCode) {
                    HttpURLConnection.HTTP_OK -> {
                        val body = BufferedReader(InputStreamReader(connection.inputStream)).use { it.readText() }
                        val decoded = Translation.fromJson(body)
                        if (decoded != null) {
                            translation = decoded
                            prefs.edit()
                                .putString(storageKey, body)
                                .putString(etagKey, connection.getHeaderField("ETag"))
                                .putLong(lastSyncKey, System.currentTimeMillis())
                                .apply()
                            checkIn(token)
                        } else {
                            extractTranslation()
                            if (translation == null) loadFallback(fallbackFile)
                        }
                    }
                    HttpURLConnection.HTTP_NOT_MODIFIED -> {
                        extractTranslation()
                        prefs.edit().putLong(lastSyncKey, System.currentTimeMillis()).apply()
                        checkIn(token)
                    }
                    else -> {
                        // 403 = token revoked. Fall back gracefully.
                        extractTranslation()
                        if (translation == null) loadFallback(fallbackFile)
                    }
                }
                connection.disconnect()
            } catch (_: Exception) {
                extractTranslation()
                if (translation == null) loadFallback(fallbackFile)
            } finally {
                resolveLanguage()
                mainHandler.post(completion)
            }
        }
    }

    // -------------------------------------------------------------------------
    // Language resolution — saved pref → device locale → "en"
    // -------------------------------------------------------------------------

    private fun resolveLanguage() {
        val codes = translation?.languages?.map { it.code }?.toSet() ?: return
        val saved = if (::prefs.isInitialized) prefs.getString(languageKey, null) else null
        if (saved != null && codes.contains(saved)) { currentLangCode = saved; return }
        val deviceCode = java.util.Locale.getDefault().language
        currentLangCode = if (codes.contains(deviceCode)) deviceCode else "en"
    }

    // -------------------------------------------------------------------------
    // Cache
    // -------------------------------------------------------------------------

    private fun extractTranslation() {
        if (!::prefs.isInitialized) return
        val json = prefs.getString(storageKey, null) ?: return
        val decoded = Translation.fromJson(json)
        translation = decoded
        if (decoded == null) prefs.edit().remove(storageKey).remove(etagKey).apply()
    }

    private fun loadFallback(fileName: String?) {
        if (!::appContext.isInitialized) return
        val name = fileName ?: "translations"
        try {
            val json = appContext.assets.open("$name.json").bufferedReader().use { it.readText() }
            translation = Translation.fromJson(json)
        } catch (_: Exception) {}
    }

    // -------------------------------------------------------------------------
    // MAU check-in — fire-and-forget, at most once per calendar month
    // -------------------------------------------------------------------------

    private fun getMauUserId(): String {
        prefs.getString(mauUserIdKey, null)?.let { return it }
        val id = UUID.randomUUID().toString()
        prefs.edit().putString(mauUserIdKey, id).apply()
        return id
    }

    private fun currentMonth(): String {
        val cal = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
        return "${cal.get(Calendar.YEAR)}-${String.format("%02d", cal.get(Calendar.MONTH) + 1)}"
    }

    private fun checkIn(token: String) {
        val month = currentMonth()
        if (prefs.getString(mauCheckinKey, null) == month) return
        val userId = getMauUserId()
        thread {
            try {
                val connection = URL(trackUrl).openConnection() as HttpURLConnection
                connection.apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json")
                    doOutput = true
                    connectTimeout = 10_000
                    readTimeout = 10_000
                }
                val body = """{"token":"$token","userId":"$userId"}"""
                connection.outputStream.use { it.write(body.toByteArray()) }
                if (connection.responseCode == HttpURLConnection.HTTP_OK) {
                    prefs.edit().putString(mauCheckinKey, month).apply()
                }
                connection.disconnect()
            } catch (_: Exception) {}
        }
    }
}

// Top-level extension so `"myKey".translate` works from any file that imports this.
val String.translate: String?
    get() {
        val code = TranslateHub.shared.current?.code ?: return null
        return TranslateHub.shared.translation?.translationsByCode?.get(code)?.get(this)
    }
