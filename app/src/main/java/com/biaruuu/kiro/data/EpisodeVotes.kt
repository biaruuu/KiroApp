package com.biaruuu.kiro.data

import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * Like and dislike counts per episode, kept in Kiro's Supabase. Anyone may read the two numbers;
 * a vote goes through the `episode-vote` function, which checks the Firebase sign-in first.
 */
object EpisodeVotes {
    data class Totals(val likes: Long, val dislikes: Long)

    private val http = OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).build()
    private val json = "application/json".toMediaType()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun parse(o: JSONObject) = Totals(o.getLong("likes"), o.getLong("dislikes"))

    /** Null when the numbers can't be fetched right now. */
    suspend fun totals(animeId: Int, episode: Int): Totals? = withContext(Dispatchers.IO) {
        try {
            val url = "${Catalog.URL}/rest/v1/rpc/episode_totals?p_anime=$animeId&p_episode=$episode"
            http.newCall(Request.Builder().url(url).header("apikey", Catalog.KEY).build()).execute().use {
                if (it.isSuccessful) parse(JSONArray(it.body!!.string()).getJSONObject(0)) else null
            }
        } catch (_: Exception) { null }
    }

    /** The signed-in person's sign-in token. Blocks, so call it off the main thread. */
    private fun token(): String? =
        FirebaseAuth.getInstance().currentUser?.let { Tasks.await(it.getIdToken(false), 10, TimeUnit.SECONDS).token }

    private fun post(token: String, body: JSONObject): String? = http.newCall(
        Request.Builder().url("${Catalog.URL}/functions/v1/episode-vote")
            .header("apikey", Catalog.KEY).header("Authorization", "Bearer $token")
            .post(body.toString().toRequestBody(json)).build(),
    ).execute().use { if (it.isSuccessful) it.body?.string() else null }

    /** Records this person's choice: 1 like, -1 dislike, 0 none. Returns the new counts. */
    suspend fun set(animeId: Int, episode: Int, vote: Int): Totals? = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject().put("animeId", animeId).put("episode", episode).put("vote", vote)
            token()?.let { post(it, body) }?.let { parse(JSONObject(it)) }
        } catch (_: Exception) { null }
    }

    /**
     * For account deletion: takes the sign-in token while the account still exists and returns the
     * step that removes its votes, to run once the deletion is confirmed.
     */
    fun prepareForget(onReady: (() -> Unit) -> Unit) {
        val user = FirebaseAuth.getInstance().currentUser ?: return onReady {}
        user.getIdToken(false).addOnCompleteListener { task ->
            val token = if (task.isSuccessful) task.result?.token else null
            onReady {
                if (token != null) scope.launch {
                    try { post(token, JSONObject().put("action", "forget")) } catch (_: Exception) { }
                }
            }
        }
    }
}
