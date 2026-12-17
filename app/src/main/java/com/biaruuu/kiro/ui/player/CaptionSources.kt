@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.biaruuu.kiro.ui.player

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import com.biaruuu.kiro.data.stream.CaptionFiles
import com.biaruuu.kiro.data.stream.StreamSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.io.File

/** Expose sidecar formats on open, then fetch bytes on the loader thread. A missing
 * caption finishes just its text stream and never replaces a working video source. */
internal class CaptionSources(context: Context, private val media: DataSource.Factory) : DataSource.Factory {
    private val offlineDir = File(context.filesDir, "dl_subs")
    private var generation = 0L
    private data class Request(val url: String, val headers: Map<String, String>, val session: CaptionFiles.Session)
    @Volatile private var requests = emptyMap<String, Request>()
    val failed = MutableStateFlow(emptySet<String>())

    fun failure(id: String) {
        val item = requests[id] ?: return
        CaptionFiles.evict(item.url, item.headers)
        failed.update { it + id }
    }

    fun cancel() {
        val active = requests
        requests = emptyMap()
        active.values.firstOrNull()?.session?.cancel()
        failed.value = emptySet()
    }

    fun load(id: String, retry: Boolean = false): ByteArray? {
        val item = requests[id] ?: return null
        if (retry) item.session.retry(item.url)
        return try {
            CaptionFiles.load(item.url, item.headers, offlineDir, item.session)
                ?.takeIf { requests[id] === item }
        } catch (_: Exception) { null }
    }

    fun configure(source: StreamSource): List<MediaItem.SubtitleConfiguration> {
        cancel()
        generation++
        val session = CaptionFiles.Session()
        val next = mutableMapOf<String, Request>()
        val tracks = source.subtitles.distinctBy { it.url }.mapIndexed { index, track ->
            val id = "$PREFIX$generation/$index"
            next[id] = Request(track.url, source.headers, session)
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(id))
                .setId(id)
                // Ask for timed cues. The parser selects the actual codec from the bytes.
                .setMimeType(MimeTypes.TEXT_VTT)
                .setLabel(track.label)
                .setLanguage(track.language)
                .setRoleFlags(if (cc.containsMatchIn(track.label)) C.ROLE_FLAG_CAPTION else 0)
                .setSelectionFlags(if (index == 0) C.SELECTION_FLAG_DEFAULT else 0)
                .build()
        }
        requests = next
        failed.value = emptySet()
        return tracks
    }

    override fun createDataSource(): DataSource {
        val upstream = media.createDataSource()
        return object : DataSource by upstream {
            private var spec: DataSpec? = null
            private var bytes: ByteArray? = null
            private var cursor = 0

            override fun open(dataSpec: DataSpec): Long {
                if (dataSpec.uri.scheme != "kiro-caption") return upstream.open(dataSpec)
                spec = dataSpec
                return C.LENGTH_UNSET.toLong()
            }

            override fun getUri(): Uri? = spec?.uri ?: upstream.uri

            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                val request = spec ?: return upstream.read(buffer, offset, length)
                if (length == 0) return 0
                if (bytes == null) {
                    val id = request.uri.toString()
                    val content = load(id)
                    if (content == null) failure(id)
                    bytes = content ?: "WEBVTT\n\n".toByteArray()
                    cursor = request.position.coerceIn(0L, bytes!!.size.toLong()).toInt()
                }
                val data = bytes!!
                if (cursor >= data.size) return C.RESULT_END_OF_INPUT
                val count = minOf(length, data.size - cursor)
                data.copyInto(buffer, offset, cursor, cursor + count)
                cursor += count
                return count
            }

            override fun close() {
                if (spec == null) upstream.close()
                spec = null
                bytes = null
                cursor = 0
            }
        }
    }

    companion object {
        const val PREFIX = "kiro-caption://track/"
        private val cc = Regex("""(?i)\b(cc|sdh|closed captions?)\b""")
    }
}
