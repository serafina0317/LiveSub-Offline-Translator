package com.example.translate

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * 100% free, zero-API-key translation engines selectable by the user.
 */
enum class TranslationEngineType(val code: Int, val label: String, val shortLabel: String) {
    SMART_AUTO(0, "智能自动（必应优先 + 离线兜底）", "智能"),
    OPUS_MT_OFFLINE(1, "内置开源离线（OPUS-MT）", "离线"),
    BING_CN_ONLY(2, "仅国内必应（免翻墙）", "必应"),
    ML_KIT_OFFLINE(3, "谷歌离线（ML Kit）", "ML Kit"),
    GOOGLE_ONLINE(4, "谷歌在线（免费）", "谷歌在线");

    companion object {
        fun fromCode(code: Int): TranslationEngineType =
            entries.firstOrNull { it.code == code } ?: SMART_AUTO
    }
}

/**
 * Decoupled translation engine interface (extensible for future offline engines such as Bergamot/NLLB).
 */
interface TranslationEngine {
    val type: TranslationEngineType
    suspend fun translate(text: String, sourceLang: String = "en", targetLang: String = "zh"): String?
}

/**
 * Domestic Bing Translator engine via https://cn.bing.com/translator + https://cn.bing.com/ttranslatev3.
 * Free, zero API key, works directly in mainland China without VPN.
 * Caches session credentials (IG, IID, key, token, cookies) and auto-refreshes on expiry.
 */
class BingCnTranslationEngine : TranslationEngine {

    override val type: TranslationEngineType = TranslationEngineType.BING_CN_ONLY

    private val client = OkHttpClient.Builder()
        .connectTimeout(TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .readTimeout(TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .writeTimeout(TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .callTimeout(TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .followRedirects(true)
        .build()

    private data class BingSession(
        val ig: String,
        val iid: String,
        val key: String,
        val token: String,
        val cookieHeader: String,
        val fetchedAtMs: Long
    )

    private val sessionMutex = Mutex()
    @Volatile private var cachedSession: BingSession? = null
    private val requestCounter = AtomicInteger(1)

    override suspend fun translate(text: String, sourceLang: String, targetLang: String): String? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null
        return withContext(Dispatchers.IO) {
            withTimeoutOrNull(TIMEOUT_MS + 500L) {
                val session = getOrRefreshSession(forceRefresh = false) ?: return@withTimeoutOrNull null
                val firstTry = executeTranslate(session, trimmed, sourceLang, targetLang)
                if (firstTry != null) return@withTimeoutOrNull firstTry

                // Token or cookie may have expired: refresh once and retry
                val refreshed = getOrRefreshSession(forceRefresh = true) ?: return@withTimeoutOrNull null
                executeTranslate(refreshed, trimmed, sourceLang, targetLang)
            }
        }
    }

    private suspend fun getOrRefreshSession(forceRefresh: Boolean): BingSession? {
        val now = System.currentTimeMillis()
        val current = cachedSession
        if (!forceRefresh && current != null && now - current.fetchedAtMs < SESSION_TTL_MS) {
            return current
        }
        return sessionMutex.withLock {
            val recheck = cachedSession
            if (!forceRefresh && recheck != null && System.currentTimeMillis() - recheck.fetchedAtMs < SESSION_TTL_MS) {
                return@withLock recheck
            }
            fetchSession()?.also { cachedSession = it }
        }
    }

    private fun fetchSession(): BingSession? {
        return try {
            val request = Request.Builder()
                .url(BING_PAGE_URL)
                .header("User-Agent", BROWSER_USER_AGENT)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(TAG, "Bing session GET failed: HTTP ${response.code}")
                    return null
                }
                val html = response.body?.string().orEmpty()
                if (html.isEmpty()) return null

                val ig = IG_REGEX.find(html)?.groupValues?.getOrNull(1) ?: return null
                val iid = IID_REGEX.find(html)?.groupValues?.getOrNull(1) ?: DEFAULT_IID
                val abuseMatch = ABUSE_PARAMS_REGEX.find(html) ?: RICH_PARAMS_REGEX.find(html) ?: return null
                val key = abuseMatch.groupValues[1]
                val token = abuseMatch.groupValues[2]

                val cookies = response.headers("Set-Cookie")
                    .mapNotNull { it.substringBefore(';').trim().takeIf { c -> c.contains('=') } }
                    .joinToString("; ")

                BingSession(
                    ig = ig,
                    iid = iid,
                    key = key,
                    token = token,
                    cookieHeader = cookies,
                    fetchedAtMs = System.currentTimeMillis()
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Bing session fetch failed: ${e.javaClass.simpleName}: ${e.message}")
            null
        }
    }

    private fun executeTranslate(
        session: BingSession,
        text: String,
        sourceLang: String,
        targetLang: String
    ): String? {
        return try {
            val count = requestCounter.getAndIncrement()
            val fromLang = if (sourceLang.equals("en", ignoreCase = true)) "en" else sourceLang
            val toLang = if (targetLang.startsWith("zh", ignoreCase = true)) "zh-Hans" else targetLang
            val url = "$BING_TRANSLATE_URL?isVertical=1&IG=${session.ig}&IID=${session.iid}.$count"

            val formBody = FormBody.Builder()
                .add("fromLang", fromLang)
                .add("text", text)
                .add("to", toLang)
                .add("token", session.token)
                .add("key", session.key)
                .add("tryFetchingGenderDebiasedTranslations", "true")
                .build()

            val requestBuilder = Request.Builder()
                .url(url)
                .header("User-Agent", BROWSER_USER_AGENT)
                .header("Referer", BING_PAGE_URL)
                .header("Origin", "https://cn.bing.com")
                .header("Accept", "*/*")
                .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
                .post(formBody)

            if (session.cookieHeader.isNotEmpty()) {
                requestBuilder.header("Cookie", session.cookieHeader)
            }

            client.newCall(requestBuilder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(TAG, "Bing translate POST failed: HTTP ${response.code}")
                    return null
                }
                val body = response.body?.string()?.trim().orEmpty()
                if (!body.startsWith("[")) {
                    Log.w(TAG, "Bing translate unexpected payload: ${body.take(120)}")
                    return null
                }
                val arr = JSONArray(body)
                if (arr.length() == 0) return null
                val translations = arr.getJSONObject(0).optJSONArray("translations") ?: return null
                if (translations.length() == 0) return null
                translations.getJSONObject(0).optString("text").trim().takeIf { it.isNotEmpty() }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Bing translate failed: ${e.javaClass.simpleName}: ${e.message}")
            null
        }
    }

    companion object {
        private const val TAG = "BingCnTranslator"
        private const val TIMEOUT_MS = 2_500L
        private const val SESSION_TTL_MS = 10 * 60 * 1000L
        private const val BING_PAGE_URL = "https://cn.bing.com/translator"
        private const val BING_TRANSLATE_URL = "https://cn.bing.com/ttranslatev3"
        private const val DEFAULT_IID = "translator.5028"
        private const val BROWSER_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

        private val IG_REGEX = Regex("""IG\s*:\s*"([A-Fa-f0-9]+)"""")
        private val IID_REGEX = Regex("""data-iid\s*=\s*"([^"]+)"""")
        private val ABUSE_PARAMS_REGEX = Regex("""params_AbusePreventionHelper\s*=\s*\[\s*(\d+)\s*,\s*"([^"]+)"""")
        private val RICH_PARAMS_REGEX = Regex("""params_RichTranslateHelper\s*=\s*\[\s*(\d+)\s*,\s*"([^"]+)"""")
    }
}

/**
 * Free Google Translate public endpoint (zero API key, suitable when Google is reachable).
 */
class GoogleOnlineTranslationEngine : TranslationEngine {

    override val type: TranslationEngineType = TranslationEngineType.GOOGLE_ONLINE

    private val client = OkHttpClient.Builder()
        .connectTimeout(TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .readTimeout(TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .callTimeout(TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .build()

    override suspend fun translate(text: String, sourceLang: String, targetLang: String): String? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null
        return withContext(Dispatchers.IO) {
            withTimeoutOrNull(TIMEOUT_MS + 300L) {
                try {
                    val sl = if (sourceLang.equals("en", ignoreCase = true)) "en" else sourceLang
                    val tl = if (targetLang.startsWith("zh", ignoreCase = true)) "zh-CN" else targetLang
                    val encoded = URLEncoder.encode(trimmed, "UTF-8")
                    val url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=$sl&tl=$tl&dt=t&q=$encoded"

                    val request = Request.Builder()
                        .url(url)
                        .header("User-Agent", BROWSER_USER_AGENT)
                        .get()
                        .build()

                    client.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) {
                            Log.w(TAG, "Google online translate failed: HTTP ${response.code}")
                            return@withTimeoutOrNull null
                        }
                        val body = response.body?.string()?.trim().orEmpty()
                        if (!body.startsWith("[")) return@withTimeoutOrNull null
                        val root = JSONArray(body)
                        val segments = root.optJSONArray(0) ?: return@withTimeoutOrNull null
                        val sb = StringBuilder()
                        for (i in 0 until segments.length()) {
                            val seg = segments.optJSONArray(i) ?: continue
                            val piece = seg.optString(0, "")
                            if (piece.isNotEmpty() && piece != "null") {
                                sb.append(piece)
                            }
                        }
                        sb.toString().trim().takeIf { it.isNotEmpty() }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Google online translate error: ${e.javaClass.simpleName}: ${e.message}")
                    null
                }
            }
        }
    }

    companion object {
        private const val TAG = "GoogleOnlineTranslator"
        private const val TIMEOUT_MS = 3_000L
        private const val BROWSER_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
    }
}
