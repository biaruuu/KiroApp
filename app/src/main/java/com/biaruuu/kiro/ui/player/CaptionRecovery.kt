@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.biaruuu.kiro.ui.player

import android.os.Looper
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.Consumer
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.extractor.text.CuesWithTiming
import androidx.media3.extractor.text.SubtitleParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext

/**
 * Media3 retains the empty extraction result of a failed sidecar. Replacing the
 * media item would rebuffer video. Instead, recover just that document, then use
 * timed player messages for its cue boundaries until the track changes.
 */
internal suspend fun recoverCaptions(
    id: String, sources: CaptionSources, exo: ExoPlayer, view: OutlinedCaptionView, delayMs: Int,
) {
    val cues = withContext(Dispatchers.IO) {
        val bytes = sources.load(id, retry = true) ?: return@withContext emptyList<CuesWithTiming>()
        val result = mutableListOf<CuesWithTiming>()
        val format = Format.Builder().setId(id).setSampleMimeType(MimeTypes.TEXT_VTT).build()
        CaptionParsers(sources::failure).create(format).parse(
            bytes, 0, bytes.size, SubtitleParser.OutputOptions.allCues(), Consumer { result.add(it) },
        )
        result.sortedBy { it.startTimeUs }
    }
    if (cues.isEmpty() || id !in sources.failed.value) return
    fun end(index: Int): Long {
        val cue = cues[index]
        return if (cue.durationUs > 0) cue.startTimeUs + cue.durationUs
            else cues.getOrNull(index + 1)?.startTimeUs ?: Long.MAX_VALUE
    }
    val ticks = Channel<Unit>(Channel.CONFLATED)
    val listener = object : Player.Listener {
        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
            ticks.trySend(Unit)
        }
    }
    exo.addListener(listener)
    var previous = Long.MIN_VALUE
    var cursor = 0
    val active = mutableListOf<Int>()
    try {
        while (exo.mediaItemCount > 0 && id in sources.failed.value) {
            val now = exo.currentPosition
            val us = (now - delayMs) * 1000L
            if (us < previous) {
                cursor = 0
                active.clear()
            }
            previous = us
            active.removeAll { end(it) <= us }
            while (cursor < cues.size && cues[cursor].startTimeUs <= us) {
                if (end(cursor) > us) active.add(cursor)
                cursor++
            }
            view.showRecovery(active.flatMap { cues[it].cues })
            val boundary = minOf(cues.getOrNull(cursor)?.startTimeUs ?: Long.MAX_VALUE,
                active.minOfOrNull { end(it) } ?: Long.MAX_VALUE)
            val message = if (boundary == Long.MAX_VALUE) null else {
                exo.createMessage { _, _ -> ticks.trySend(Unit) }.setLooper(Looper.getMainLooper())
                    .setPosition((boundary + 999) / 1000 + delayMs).send()
            }
            try { ticks.receive() } finally { message?.cancel() }
        }
    } finally {
        exo.removeListener(listener)
        ticks.close()
        view.showRecovery(null)
    }
}
