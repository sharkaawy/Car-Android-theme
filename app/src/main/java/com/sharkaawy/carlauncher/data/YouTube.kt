package com.sharkaawy.carlauncher.data

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class Video(val id: String, val title: String, val channel: String, val thumb: String?)

enum class SearchProblem { NO_KEY, OFFLINE, QUOTA, BAD_KEY, NOT_ENABLED, RESTRICTED, OTHER }

sealed interface SearchResult {
    data class Found(val videos: List<Video>) : SearchResult
    data class Failed(val problem: SearchProblem, val detail: String? = null) : SearchResult
}

/** The API sends titles with HTML entities ("Tom &amp; Jerry"); show them as people wrote them. */
fun unescapeHtml(s: String): String = s
    .replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'")
    .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")

fun searchUrl(query: String, key: String): String =
    "https://www.googleapis.com/youtube/v3/search?part=snippet&type=video&maxResults=20&videoEmbeddable=true&safeSearch=none" +
        "&q=" + URLEncoder.encode(query, "UTF-8") + "&key=" + URLEncoder.encode(key, "UTF-8")

fun parseSearch(json: String): List<Video> {
    val items = JSONObject(json).optJSONArray("items") ?: return emptyList()
    return buildList {
        for (i in 0 until items.length()) {
            val item = items.getJSONObject(i)
            val id = item.optJSONObject("id")?.optString("videoId").orEmpty()
            val snippet = item.optJSONObject("snippet") ?: continue
            if (id.isEmpty()) continue
            val thumbs = snippet.optJSONObject("thumbnails")
            val thumb = (thumbs?.optJSONObject("medium") ?: thumbs?.optJSONObject("default"))?.optString("url")?.takeIf { it.isNotEmpty() }
            add(Video(id, unescapeHtml(snippet.optString("title")), unescapeHtml(snippet.optString("channelTitle")), thumb))
        }
    }
}

/** Turns an error reply from the API into something the driver can act on; Google's own message is kept as the detail. */
fun parseFailure(httpCode: Int, body: String): SearchResult.Failed {
    val error = runCatching { JSONObject(body).optJSONObject("error") }.getOrNull()
    val reason = error?.optJSONArray("errors")?.optJSONObject(0)?.optString("reason").orEmpty()
    val message = error?.optString("message")?.takeIf { it.isNotEmpty() }
    val text = message.orEmpty().lowercase()
    val problem = when {
        reason in listOf("quotaExceeded", "rateLimitExceeded", "dailyLimitExceeded") -> SearchProblem.QUOTA
        reason == "keyInvalid" || "api key not valid" in text || "api key expired" in text -> SearchProblem.BAD_KEY
        reason == "accessNotConfigured" || "has not been used in project" in text || "is disabled" in text -> SearchProblem.NOT_ENABLED
        // The key itself is fine but restricted to other apps, websites or IP addresses.
        reason in listOf("forbidden", "ipRefererBlocked") || "are blocked" in text || "referer" in text || "restriction" in text -> SearchProblem.RESTRICTED
        else -> SearchProblem.OTHER
    }
    return SearchResult.Failed(problem, message ?: "HTTP $httpCode")
}

object YouTubeApi {
    /** Blocking: call from a background thread. */
    fun search(query: String, key: String?, androidPackage: String? = null, androidCertSha1: String? = null): SearchResult {
        if (key.isNullOrBlank()) return SearchResult.Failed(SearchProblem.NO_KEY)
        val c = URL(searchUrl(query, key)).openConnection() as HttpURLConnection
        return try {
            c.connectTimeout = 8000
            c.readTimeout = 10_000
            // A key restricted to "Android apps" is only accepted when the request says which app signed it.
            if (androidPackage != null && androidCertSha1 != null) {
                c.setRequestProperty("X-Android-Package", androidPackage)
                c.setRequestProperty("X-Android-Cert", androidCertSha1)
            }
            val code = c.responseCode
            if (code == 200) {
                SearchResult.Found(parseSearch(c.inputStream.bufferedReader().use { it.readText() }))
            } else {
                parseFailure(code, c.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty())
            }
        } catch (e: IOException) {
            SearchResult.Failed(SearchProblem.OFFLINE, e.message)
        } finally {
            c.disconnect()
        }
    }
}
