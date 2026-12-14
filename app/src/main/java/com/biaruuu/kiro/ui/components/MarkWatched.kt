package com.biaruuu.kiro.ui.components

import android.content.Context
import com.biaruuu.kiro.data.AniListRepository
import com.biaruuu.kiro.data.CloudSync
import com.biaruuu.kiro.data.WatchedStore
import com.biaruuu.kiro.ui.detail.releasedEpisodes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** "Mark as Watched" for a whole series or one episode, with the toast that lets the user undo it. */
object MarkWatched {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /**
     * Marks every released episode of the series. [released] is the number of aired episodes when the caller
     * already knows it (the details page); otherwise the details are fetched first.
     */
    fun series(context: Context, id: Int, title: String, poster: String, released: Int? = null) {
        val app = context.applicationContext
        if (!CloudSync.allowed(app)) { CloudSync.requireLogin(app); return }
        scope.launch {
            val count = released ?: withContext(Dispatchers.IO) {
                try {
                    val d = AniListRepository.loadDetail(id)
                    releasedEpisodes(d.episodes, d.nextEpisode, d.anime.status).maxOfOrNull { it.number }
                        ?: if (d.nextEpisode <= 0) d.episodes.size else 0
                } catch (_: Exception) { 0 }
            }
            if (count <= 0) {
                KiroToast.show("Nothing has aired yet, so there is nothing to mark.", KiroToast.Kind.Info)
                return@launch
            }
            val snap = WatchedStore.markAllWatched(app, id, title, poster, count)
            if (snap == null) {
                KiroToast.show("Couldn't mark as watched.", KiroToast.Kind.Error)
                return@launch
            }
            KiroToast.show("$title successfully marked as watched.", KiroToast.Kind.Success, "Undo") {
                WatchedStore.restore(app, id, snap)
            }
        }
    }

    /** Marks one episode watched, or unwatched when [watched] is false. */
    fun episode(context: Context, id: Int, title: String, poster: String, episode: Int, total: Int, watched: Boolean) {
        val app = context.applicationContext
        if (!CloudSync.allowed(app)) { CloudSync.requireLogin(app); return }
        val snap = WatchedStore.setEpisodeWatched(app, id, title, poster, episode, total, watched)
        if (snap == null) {
            KiroToast.show("Couldn't save that.", KiroToast.Kind.Error)
            return
        }
        KiroToast.show(
            if (watched) "Episode $episode successfully marked as watched." else "Episode $episode marked as unwatched.",
            KiroToast.Kind.Success, "Undo",
        ) { WatchedStore.restore(app, id, snap) }
    }
}
