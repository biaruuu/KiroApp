package com.biaruuu.kiro.data

import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONObject

/** GIF search for the community chat. Talks to the Kiro server, which holds the KLIPY key. */
object GifApi {
    private const val BASE = "https://kiro-watchparty.onrender.com"

    class Gif(val slug: String, val title: String, val preview: String, val url: String, val w: Int, val h: Int) {
        /** The address that goes into a chat message; the size rides along after the # so it can be laid out before it loads. */
        val message: String get() = if (w > 0 && h > 0) "$url#${w}x$h" else url
    }

    class Page(val items: List<Gif>, val next: Boolean)

    class GifError(val reason: String) : Exception(reason)

    /** Blocking; call from a background thread. An empty [query] gives the trending GIFs. */
    fun search(query: String, page: Int): Page {
        val url = "$BASE/gifs".toHttpUrl().newBuilder()
            .addQueryParameter("q", query.trim())
            .addQueryParameter("page", page.toString())
            .build()
        HttpClientProvider.get().newCall(Request.Builder().url(url).build()).execute().use { r ->
            val body = r.body?.string().orEmpty()
            if (r.code == 503) throw GifError("GIFs aren't switched on yet.")
            if (r.code == 429) throw GifError("Slow down a little.")
            if (!r.isSuccessful) throw GifError("Couldn't load GIFs.")
            val j = JSONObject(body)
            val arr = j.optJSONArray("items")
            val out = ArrayList<Gif>()
            if (arr != null) for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val pv = o.optJSONObject("preview") ?: continue
                out.add(Gif(o.optString("slug"), o.optString("title"), pv.optString("url"), o.optString("url"), o.optInt("w"), o.optInt("h")))
            }
            return Page(out, j.optBoolean("next"))
        }
    }

    /** Tells KLIPY a GIF was shared (their analytics ask for it). Fire and forget. */
    fun shared(slug: String, query: String) {
        Thread {
            runCatching {
                val url = "$BASE/gifs/share".toHttpUrl().newBuilder()
                    .addQueryParameter("slug", slug).addQueryParameter("q", query.trim()).build()
                HttpClientProvider.get().newCall(Request.Builder().url(url).post(FormBody.Builder().build()).build()).execute().close()
            }
        }.start()
    }

    /** Width ÷ height of a GIF address made by [Gif.message], or 0 when it has none. */
    fun ratio(address: String): Float {
        val frag = address.substringAfter('#', "")
        val w = frag.substringBefore('x').toFloatOrNull() ?: return 0f
        val h = frag.substringAfter('x', "").toFloatOrNull() ?: return 0f
        return if (w > 0 && h > 0) (w / h).coerceIn(0.4f, 3f) else 0f
    }
}
