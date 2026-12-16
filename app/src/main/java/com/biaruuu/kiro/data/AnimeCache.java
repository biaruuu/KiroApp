package com.biaruuu.kiro.data;

import androidx.annotation.Nullable;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Remembers every anime the app has already loaded, so the details page can show the title,
 * artwork and synopsis instantly while the full details are still downloading.
 */
public final class AnimeCache {

    private static final ConcurrentHashMap<Integer, Anime> CACHE = new ConcurrentHashMap<>();

    // Save the season-specific cross-reference from catalog results so language checks can
    // start without waiting for the larger Details response.
    private static final ConcurrentHashMap<Integer, Integer> MAL_IDS = new ConcurrentHashMap<>();

    static void rememberMalId(int id, int malId) {
        if (malId > 0) MAL_IDS.put(id, malId);
    }

    public static int malId(int id) {
        return MAL_IDS.getOrDefault(id, 0);
    }

    private AnimeCache() {
    }

    public static void put(Anime anime) {
        CACHE.put(anime.getId(), anime);
    }

    /** A snapshot of everything seen so far (for instant local search). */
    public static java.util.List<Anime> all() {
        return new java.util.ArrayList<>(CACHE.values());
    }

    @Nullable
    public static Anime get(int id) {
        return CACHE.get(id);
    }
}
