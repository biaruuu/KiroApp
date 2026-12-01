package com.biaruuu.kiro.data.stream

import com.biaruuu.kiro.data.SenpaiDub

/**
 * Tagalog-dubbed episodes from the Senpai Tambayan library (see [SenpaiDub]). Only direct video files are
 * offered (the site's embed pages cannot be played natively); the player reports a link that fails.
 */
class SenpaiDubProvider : StreamProvider {
    override fun getName() = "Filipino Dub"

    override fun resolve(request: StreamRequest): List<StreamSource> {
        val titles = listOfNotNull(request.titleEnglish, request.titleRomaji, request.title)
        val headers = mapOf("User-Agent" to SenpaiDub.UA, "Referer" to SenpaiDub.SITE + "/")
        val out = ArrayList<StreamSource>()
        val seen = HashSet<String>()
        for (link in SenpaiDub.weblinksFor(request.animeId, titles)) {
            val page = SenpaiDub.page(link) ?: continue
            val ep = page.episodes.firstOrNull { it.number == request.episode } ?: continue
            val slots = listOf("Server 1" to ep.server1, "Server 2" to ep.server2)
            for ((label, url) in slots) {
                if (url == null || !seen.add(url)) continue
                val kind = SenpaiDub.kind(url)
                if (kind == "embed") {
                    SenpaiDub.bloggerFiles(url).take(2).forEach { (file, h) ->
                        out.add(StreamSource("$name · $label", file, h, false, emptyList(), "dub").withLatency(900).withHeaders(mapOf("User-Agent" to SenpaiDub.UA)))
                    }
                    continue
                }
                out.add(StreamSource("$name · $label", url, 0, kind == "hls", emptyList(), "dub").withLatency(800).withHeaders(headers))
            }
            if (out.isNotEmpty()) break
        }
        return out
    }
}
