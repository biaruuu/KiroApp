package com.biaruuu.kiro.data

import android.content.Context
import com.biaruuu.kiro.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject

/** Looks up the newest published version and its release notes, and remembers what was announced. */
object UpdateChecker {

    /** [code] is the build number the release carries (0 when a release does not say). It, not the version text, decides what is newer. */
    class Release(val version: String, val notes: String, val apkUrl: String, val published: String = "", val code: Int = 0) {
        /** True for a build only the developer can see yet (not live for everyone). */
        var testing: Boolean = false
    }

    // New builds are published to the public Kirodownload repo; the older KiroApp releases are still read so
    // nobody misses an update while the move happens.
    private val APIS = listOf(
        "https://api.github.com/repos/biaruuu/Kirodownload/releases",
        "https://api.github.com/repos/biaruuu/KiroApp/releases",
    )
    private const val PREFS = "kiro_update"

    /** "latest" (open the update page) or "current" (show what changed in this version); consumed by the UI. */
    val request = MutableStateFlow<String?>(null)

    val currentVersion: String get() = BuildConfig.VERSION_NAME.substringBefore('-')

    /**
     * The newest build this person may be offered. Everyone gets builds up to the one the developer made live
     * (see [Rollout]); the developer also gets the newer test builds, flagged [Release.testing].
     */
    suspend fun latest(): Release? {
        val admin = Rollout.isAdminNow()
        val allowed = Rollout.allowed()
        val best = listAll(30).filter { it.code > 0 }
            .filter { admin || it.code <= allowed || it.code <= BuildConfig.VERSION_CODE }
            .maxByOrNull { it.code } ?: return null
        best.testing = best.code > allowed
        return best
    }

    private val listTags = HashMap<String, String>()
    private val listCache = HashMap<String, List<Release>>()

    /** Releases from every source, drafts and test tags left out. Repeat checks answer 304 and cost nothing. */
    private suspend fun listAll(limit: Int): List<Release> = withContext(Dispatchers.IO) {
        val all = ArrayList<Release>()
        for (api in APIS) {
            val url = "$api?per_page=$limit"
            try {
                val builder = Request.Builder().url(url).header("Accept", "application/vnd.github+json")
                synchronized(listTags) { listTags[url] }?.let { builder.header("If-None-Match", it) }
                HttpClientProvider.get().newCall(builder.build()).execute().use { r ->
                    if (r.code == 304) {
                        synchronized(listTags) { listCache[url] }?.let { all.addAll(it) }
                    } else if (r.isSuccessful) {
                        val arr = org.json.JSONArray(r.body?.string().orEmpty())
                        val rows = (0 until arr.length()).mapNotNull { parse(arr.getJSONObject(it)) }.filter { !it.version.contains('-') }
                        r.header("ETag")?.let { t -> synchronized(listTags) { listTags[url] = t; listCache[url] = rows } }
                        all.addAll(rows)
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                synchronized(listTags) { listCache[url] }?.let { all.addAll(it) }
            }
        }
        all
    }

    /** True when [r] is newer than the installed app. Only the build number decides (releases from before build numbers carry none and never count). */
    fun isNewer(r: Release): Boolean =
        r.code > BuildConfig.VERSION_CODE

    /** Set while the installed app is older than the newest release: the app then shows the "please update" page. */
    val required = MutableStateFlow<Release?>(null)

    private val codeMark = Regex("<!--\\s*kiro-code:(\\d+)\\s*-->")

    /** Notes meant for users: no hidden marks, links or addresses. */
    private fun publicNotes(raw: String): String = raw
        .replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
        .replace(Regex("https?://\\S+"), "")
        .replace(Regex("[\\w.+-]+@[\\w-]+\\.[\\w.]+"), "")
        .trim()

    /** Newest published versions first, for the Notifications page. Builds still in testing are hidden from everyone but the developer. */
    suspend fun recent(limit: Int = 12): List<Release> {
        val admin = Rollout.isAdminNow()
        val allowed = Rollout.allowed()
        return listAll(limit)
            .filter { admin || it.code == 0 || it.code <= allowed }
            .distinctBy { it.version }
            .sortedByDescending { it.published }
            .take(limit)
    }

    /** Every build the developer can manage, newest first (the Release tab). */
    suspend fun all(): List<Release> = listAll(30).filter { it.code > 0 }.distinctBy { it.code }.sortedByDescending { it.code }

    private fun parse(json: JSONObject): Release? {
        if (json.optBoolean("draft")) return null
        // The release title ("Kiro v1.0.1") is the version people see; the tag can differ (see the release workflow).
        val named = Regex("v?(\\d+\\.\\d+\\.\\d+)").find(json.optString("name"))?.groupValues?.get(1)
        val version = named ?: json.optString("tag_name").removePrefix("v")
        if (version.isEmpty()) return null
        val apk = json.optJSONArray("assets")?.let { arr ->
            (0 until arr.length()).map { arr.getJSONObject(it) }
                .firstOrNull { it.optString("name").endsWith(".apk") }
                ?.optString("browser_download_url").orEmpty()
        }.orEmpty()
        val body = json.optString("body")
        val code = codeMark.find(body)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        return Release(version, publicNotes(body), apk, json.optString("published_at").take(10), code)
    }

    // The checks run every minute while the app is open. GitHub answers "304 Not Modified" to a
    // repeat request with the same ETag, and those answers don't count against its rate limit.
    private val etags = HashMap<String, String>()
    private val cached = HashMap<String, Release>()

    suspend fun forVersion(version: String): Release? {
        for (api in APIS) fetch("$api/tags/v$version")?.let { return it }
        return null
    }

    private suspend fun fetch(url: String): Release? = withContext(Dispatchers.IO) {
        try {
            val builder = Request.Builder().url(url).header("Accept", "application/vnd.github+json")
            synchronized(etags) { etags[url] }?.let { builder.header("If-None-Match", it) }
            HttpClientProvider.get().newCall(builder.build()).execute().use { r ->
                if (r.code == 304) return@withContext synchronized(etags) { cached[url] }
                if (!r.isSuccessful) return@withContext null
                val release = parse(JSONObject(r.body?.string().orEmpty())) ?: return@withContext null
                r.header("ETag")?.let { tag -> synchronized(etags) { etags[url] = tag; cached[url] = release } }
                release
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    /** "1.15.0" vs "1.14.2": true when [latest] is newer than [current]. */
    fun isNewer(latest: String, current: String): Boolean {
        val a = latest.split('.').map { it.toIntOrNull() ?: 0 }
        val b = current.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** True once per build: the first time a user opens the app after updating to it. */
    fun consumeJustUpdated(c: Context): Boolean {
        val p = prefs(c)
        val code = BuildConfig.VERSION_CODE
        val lastCode = p.getInt("last_seen_code", 0)
        val legacy = p.getString("last_seen_version", null)
        p.edit().putInt("last_seen_code", code).putString("last_seen_version", currentVersion).apply()
        return if (lastCode > 0) code > lastCode else legacy != null && legacy != currentVersion
    }

    /** True while there is a published version newer than both the installed one and the last one the user looked at. */
    val unread = MutableStateFlow(false)
    private var latestVersion: String? = null

    /** The newest version this device last saw on the Notifications page (the installed one if none). */
    fun seenVersion(c: Context): String = prefs(c).getString("notif_seen", null) ?: currentVersion

    fun onLatest(c: Context, release: Release) {
        latestVersion = release.version
        val newer = isNewer(release)
        unread.value = newer && release.version != seenVersion(c)
        required.value = if (newer && release.apkUrl.isNotEmpty()) release
        else minimumRelease?.takeIf { it.code > BuildConfig.VERSION_CODE }
    }

    /** Built from the developer's `config/minimum`; keeps the gate up even when GitHub cannot be reached. */
    @Volatile private var minimumRelease: Release? = null

    /** Only downloads from the project's GitHub releases are ever offered, even if the setting were tampered with. */
    private fun trustedApk(url: String): Boolean {
        val u = try { java.net.URI(url) } catch (_: Exception) { return false }
        val host = u.host?.lowercase() ?: return false
        return u.scheme == "https" && (host == "github.com" || host.endsWith(".githubusercontent.com") || host == "githubusercontent.com")
    }

    /** Called with the current minimum. Blocks the app when this build is older than it. */
    fun applyMinimum(min: Rollout.Minimum?) {
        val rel = min?.takeIf { it.code > BuildConfig.VERSION_CODE && trustedApk(it.apkUrl) }
            ?.let { Release(it.version.ifBlank { "latest" }, it.notes, it.apkUrl, "", it.code) }
        val old = minimumRelease
        minimumRelease = rel
        if (rel != null) {
            if (required.value == null || (required.value?.code ?: 0) < rel.code) required.value = rel
        } else if (old != null && required.value === old) {
            required.value = null
        }
    }

    fun markSeen(c: Context) {
        latestVersion?.let { prefs(c).edit().putString("notif_seen", it).apply() }
        unread.value = false
    }

    /** True when this version has not been announced yet, or the last announcement is over 12 hours old (it may have been swiped away). */
    fun shouldNotify(c: Context, version: String): Boolean {
        val p = prefs(c)
        if (p.getString("notified_version", null) != version) return true
        return System.currentTimeMillis() - p.getLong("notified_at", 0L) > 12 * 3600_000L
    }

    /** Forgets the last announcement so the next check announces again (the Release tab's "Check now"). */
    fun resetNotified(c: Context) {
        prefs(c).edit().remove("notified_version").remove("notified_at").apply()
    }

    /** Remembers an announcement that really reached the notification shade. */
    fun markNotified(c: Context, version: String) {
        prefs(c).edit().putString("notified_version", version).putLong("notified_at", System.currentTimeMillis()).apply()
    }
}
