package com.biaruuu.kiro.ui.home

import com.biaruuu.kiro.data.WatchHistory

internal data class WatchTarget(val episode: Int?, val label: String)

internal fun WatchHistory.Entry.canResume() =
    episode > 0 && positionMs >= 10_000 && (durationMs <= 0 || progress() < .93f)

/** Both entry points use the playback number. A season part can have its own display numbering. */
internal fun watchTarget(
    available: Iterable<Int>, watched: Set<Int>, resume: Int?, display: (Int) -> Int = { it },
): WatchTarget {
    val first = available.firstOrNull() ?: return WatchTarget(null, "Coming Soon")
    if (resume != null && resume in available && resume !in watched) {
        return WatchTarget(resume, "Resume E${display(resume)}")
    }
    val next = available.firstOrNull { it !in watched } ?: return WatchTarget(first, "Watch Again")
    return WatchTarget(next, if (next == first) "Start Watching E${display(next)}" else "Continue Watching E${display(next)}")
}
