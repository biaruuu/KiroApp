package com.biaruuu.kiro.data.stream

import android.net.Uri
import android.util.LruCache
import com.biaruuu.kiro.data.HttpClientProvider
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Only complete standalone subtitle documents come through here, never HLS segments or video. */
internal object CaptionFiles {
    private const val MAX = 4 * 1024 * 1024
    private val nativeAvailable by lazy {
        try { System.loadLibrary("kiro_captions"); true } catch (_: UnsatisfiedLinkError) { false }
    }
    private external fun normalizeNative(data: ByteArray): ByteArray?

    private val client by lazy {
        HttpClientProvider.get().newBuilder().callTimeout(4, TimeUnit.SECONDS).build()
    }
    private data class Key(val url: String, val headers: Map<String, String>)
    private val cache = object : LruCache<Key, ByteArray>(6 * 1024 * 1024) {
        override fun sizeOf(key: Key, value: ByteArray) = value.size
    }
    private val locks = Array(32) { Any() }

    fun evict(url: String, headers: Map<String, String>) {
        cache.remove(Key(url, headers))
    }

    /** Synchronize only matching buckets. Playback and offline saves can share the same response. */
    fun load(url: String, headers: Map<String, String>, offlineDir: File): ByteArray? {
        val uri = Uri.parse(url)
        if (uri.scheme == "file") {
            val file = File(uri.path ?: return null).canonicalFile
            if (file.parentFile != offlineDir.canonicalFile || file.length() !in 1L..MAX.toLong()) return null
            return prepare(file.readBytes())
        }
        if (uri.scheme != "http" && uri.scheme != "https") return null
        val key = Key(url, headers)
        return synchronized(locks[key.hashCode() and 31]) {
            cache.get(key)?.let { return@synchronized it }
            val request = Request.Builder().url(url).apply {
                headers.forEach { (name, value) -> header(name, value) }
            }.build()
            var result: ByteArray? = null
            for (attempt in 0..1) {
                if (Thread.currentThread().isInterrupted) break
                try {
                    val call = if (attempt == 0) request else request.newBuilder().header("Cache-Control", "no-cache").build()
                    client.newCall(call).execute().use { response ->
                        if (response.isSuccessful && (response.body?.contentLength() ?: -1L) <= MAX) {
                            result = prepare(response.peekBody(MAX + 1L).bytes())
                        } else if (response.code in 400..499 && response.code != 408) {
                            return@synchronized null
                        }
                    }
                    if (result != null) break
                } catch (_: IOException) {
                    // One bounded retry. No recursive player failover for a missing subtitle.
                }
            }
            result?.also { cache.put(key, it) }
        }
    }

    private val xml = Regex("""(?is)^(?:<\?xml.*?\?>\s*)?(?:<!--.*?-->\s*)*<(?:\w+:)?tt(?:\s|>)""")
    private val lyrics = Regex("""(?m)^\[\d{1,4}:\d\d(?:[.,]\d+)?\]""")
    private val sbv = Regex("""(?m)^\d+:\d\d:\d\d\.\d+,\d+:\d\d:\d\d\.\d+""")

    private fun prepare(data: ByteArray): ByteArray? {
        if (data.size !in 2..MAX) return null
        val charset = when {
            data[0] == 0xff.toByte() && data[1] == 0xfe.toByte() -> Charsets.UTF_16LE
            data[0] == 0xfe.toByte() && data[1] == 0xff.toByte() -> Charsets.UTF_16BE
            data[0] == 0.toByte() -> Charsets.UTF_16BE
            data[1] == 0.toByte() -> Charsets.UTF_16LE
            else -> Charsets.UTF_8
        }
        val decoded = String(data, charset)
        val text = (if (charset == Charsets.UTF_8 && '\uFFFD' in decoded)
            String(data, java.nio.charset.Charset.forName("windows-1252")) else decoded).trimStart { it == '\uFEFF' || it.isWhitespace() }
        if (text.isEmpty() || '\u0000' in text) return null
        if (text.startsWith('<')) {
            if (!xml.containsMatchIn(text)) return null
            return text.replaceFirst(Regex("""(?i)^<\?xml[^>]*\?>"""), "").trimStart().toByteArray()
        }
        if ("-->" !in text && "[Events]" !in text && !lyrics.containsMatchIn(text) && !sbv.containsMatchIn(text)) return null
        val utf8 = text.toByteArray()
        val converted = if (nativeAvailable) {
            try { normalizeNative(utf8) } catch (_: UnsatisfiedLinkError) { null }
        } else null
        return converted ?: utf8
    }

    fun mime(data: ByteArray): String {
        val header = String(data, 0, minOf(1024, data.size), Charsets.UTF_8).trimStart()
        return when {
            header.startsWith("WEBVTT") -> "text/vtt"
            header.startsWith("<") -> "application/ttml+xml"
            header.startsWith("[") || header.startsWith(";") -> "text/x-ssa"
            else -> "application/x-subrip"
        }
    }
}
