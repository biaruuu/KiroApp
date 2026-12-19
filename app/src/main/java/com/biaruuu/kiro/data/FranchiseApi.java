package com.biaruuu.kiro.data;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import okhttp3.MediaType;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Finds every season of a franchise ("Season 3 Part 1", "Season 3 Part 2", movies...) by walking
 * the PREQUEL / SEQUEL links on AniList in both directions, one batched request per level.
 */
public final class FranchiseApi {

    private static final String ENDPOINT = "https://graphql.anilist.co";
    private static final MediaType JSON_TYPE = MediaType.get("application/json; charset=utf-8");
    private static final ExecutorService POOL = Executors.newCachedThreadPool();
    private static final int MAX_ENTRIES = 40;
    private static final int MAX_ROUNDS = 5;
    private static final long FRANCHISE_TTL_MS = 24L * 60 * 60 * 1000L;
    private static final long STALE_TTL_MS = 7L * 24 * 60 * 60 * 1000L;

    private FranchiseApi() {
    }

    @NonNull
    public static AniListApi.Cancelable load(
            int id, @NonNull AniListApi.Callback<List<SeasonEntry>> callback) {
        return load(id, null, callback);
    }

    /**
     * [seedIds] are the prequels / sequels the details answer already listed; they join the first
     * round so the walk does not spend a request to learn them again.
     */
    @NonNull
    public static AniListApi.Cancelable load(
            int id, @Nullable List<Integer> seedIds,
            @NonNull AniListApi.Callback<List<SeasonEntry>> callback) {
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        POOL.execute(() -> {
            try {
                List<SeasonEntry> result = walk(id, seedIds, cancelled);
                if (!cancelled.get()) {
                    callback.onSuccess(result);
                }
            } catch (Exception e) {
                if (!cancelled.get()) {
                    callback.onError(e);
                }
            }
        });
        return () -> cancelled.set(true);
    }

    /** True when a fresh saved list exists, so the page can show it without waiting. */
    public static boolean hasSaved(int id) {
        return readCache(id, FRANCHISE_TTL_MS) != null;
    }

    private static String cacheKey(int id) {
        return ApiDiskCache.key("franchise:v2:" + id);
    }

    @Nullable
    private static List<SeasonEntry> readCache(int id, long maxAgeMs) {
        String text = ApiDiskCache.get(cacheKey(id), maxAgeMs);
        if (text == null) {
            return null;
        }
        try {
            JSONArray arr = new JSONArray(text);
            List<SeasonEntry> list = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                list.add(new SeasonEntry(o.getInt("id"), o.getString("title"), o.optInt("sort"),
                        o.optInt("eps"), o.optString("fmt", "")));
            }
            return list.isEmpty() ? null : list;
        } catch (Exception e) {
            return null;
        }
    }

    /** The finished list is saved under EVERY member id, so another season opens without a walk. */
    private static void writeCache(List<SeasonEntry> list) {
        if (list.isEmpty()) {
            return;
        }
        try {
            JSONArray arr = new JSONArray();
            for (SeasonEntry e : list) {
                arr.put(new JSONObject().put("id", e.getId()).put("title", e.getTitle())
                        .put("sort", e.getSortKey()).put("eps", e.getEpisodes()).put("fmt", e.getFormat()));
            }
            String text = arr.toString();
            for (SeasonEntry e : list) {
                ApiDiskCache.put(cacheKey(e.getId()), text);
            }
        } catch (Exception ignored) {
            // Best effort.
        }
    }

    private static List<SeasonEntry> walk(int startId, @Nullable List<Integer> seedIds, AtomicBoolean cancelled)
            throws Exception {
        List<SeasonEntry> saved = readCache(startId, FRANCHISE_TTL_MS);
        if (saved != null) {
            AniListGate.noteCacheHit();
            return saved;
        }
        try {
            List<SeasonEntry> list = walkNetwork(startId, seedIds, cancelled);
            if (!cancelled.get()) {
                writeCache(list);
            }
            return list;
        } catch (java.io.IOException e) {
            // AniList busy or offline: an older saved list is better than a hidden dropdown.
            List<SeasonEntry> old = readCache(startId, STALE_TTL_MS);
            if (old != null) {
                if (e instanceof AniListGate.RateLimitedException) {
                    AniListGate.noteStaleUsed();
                }
                return old;
            }
            throw e;
        }
    }

    private static List<SeasonEntry> walkNetwork(int startId, @Nullable List<Integer> seedIds, AtomicBoolean cancelled)
            throws Exception {
        Map<Integer, SeasonEntry> shown = new HashMap<>();
        Set<Integer> seen = new LinkedHashSet<>();
        List<Integer> frontier = new ArrayList<>();
        frontier.add(startId);
        seen.add(startId);
        for (int i = 0; seedIds != null && i < seedIds.size() && seen.size() < 12; i++) {
            Integer seed = seedIds.get(i);
            if (seed != null && seen.add(seed)) {
                frontier.add(seed);
            }
        }

        for (int round = 0; round < MAX_ROUNDS && !frontier.isEmpty() && !cancelled.get(); round++) {
            StringBuilder q = new StringBuilder("query {");
            for (int i = 0; i < frontier.size(); i++) {
                q.append(" a").append(i).append(": Media(id: ").append(frontier.get(i))
                        .append(", type: ANIME) { id format title { romaji english }")
                        .append(" episodes status isAdult nextAiringEpisode { episode } startDate { year month day }")
                        .append(" relations { edges { relationType(version: 2) node { id type format } } } }");
            }
            q.append(" }");
            JSONObject data = fetch(q.toString(), cancelled).optJSONObject("data");
            List<Integer> next = new ArrayList<>();
            for (int i = 0; data != null && i < frontier.size(); i++) {
                JSONObject media = data.optJSONObject("a" + i);
                if (media == null) {
                    continue;
                }
                int id = media.optInt("id");
                String format = media.optString("format", "");
                if (media.optBoolean("isAdult")) continue;
                boolean extra = "OVA".equals(format) || "SPECIAL".equals(format);
                boolean wanted = id == startId || extra || format.equals("TV") || format.equals("TV_SHORT")
                        || format.equals("ONA") || format.equals("MOVIE");
                String status = media.optString("status");
                if (wanted && (id == startId || !("NOT_YET_RELEASED".equals(status) || "CANCELLED".equals(status)))) {
                    JSONObject nextAir = media.optJSONObject("nextAiringEpisode");
                    int aired = nextAir != null ? Math.max(0, nextAir.optInt("episode") - 1)
                            : "FINISHED".equals(status) ? media.optInt("episodes", 0) : 0;
                    shown.put(id, new SeasonEntry(id, titleOf(media), sortKeyOf(media), aired, format));
                }
                // A side special belongs in the picker but must not pull in another franchise.
                if (extra && id != startId) continue;
                JSONObject relations = media.optJSONObject("relations");
                JSONArray edges = relations != null ? relations.optJSONArray("edges") : null;
                for (int e = 0; edges != null && e < edges.length(); e++) {
                    JSONObject edge = edges.optJSONObject(e);
                    JSONObject node = edge != null ? edge.optJSONObject("node") : null;
                    if (node == null || !"ANIME".equals(node.optString("type"))) {
                        continue;
                    }
                    String type = edge.optString("relationType");
                    int nodeId = node.optInt("id");
                    String kind = node.optString("format");
                    boolean special = "SIDE_STORY".equals(type) && ("OVA".equals(kind) || "SPECIAL".equals(kind));
                    boolean parent = extra && id == startId && "PARENT".equals(type);
                    if (("PREQUEL".equals(type) || "SEQUEL".equals(type) || special || parent)
                            && seen.size() < MAX_ENTRIES && seen.add(nodeId)) {
                        next.add(nodeId);
                    }
                }
            }
            frontier = next;
        }

        List<SeasonEntry> list = new ArrayList<>(shown.values());
        Collections.sort(list, (a, b) -> {
            int ka = a.getSortKey() == 0 ? Integer.MAX_VALUE : a.getSortKey();
            int kb = b.getSortKey() == 0 ? Integer.MAX_VALUE : b.getSortKey();
            return ka == kb ? Integer.compare(a.getId(), b.getId()) : Integer.compare(ka, kb);
        });
        return list;
    }

    private static String titleOf(JSONObject media) {
        JSONObject title = media.optJSONObject("title");
        String name = title != null && !title.isNull("english") ? title.optString("english") : "";
        if (name.isEmpty() && title != null && !title.isNull("romaji")) {
            name = title.optString("romaji");
        }
        return name.isEmpty() ? "Untitled" : name;
    }

    private static int sortKeyOf(JSONObject media) {
        JSONObject d = media.optJSONObject("startDate");
        if (d == null || d.isNull("year")) {
            return 0;
        }
        return d.optInt("year") * 10000 + d.optInt("month") * 100 + d.optInt("day");
    }

    private static JSONObject fetch(String query, AtomicBoolean cancelled) throws Exception {
        JSONObject body = new JSONObject();
        body.put("query", query);
        AniListGate.Reply r = AniListGate.post(body.toString(), "franchise", AniListGate.Priority.USER, cancelled::get);
        // AniList answers 404 with partial data when one id is missing; the data is still usable.
        if ((r.code < 200 || r.code >= 300) && !r.body.contains("\"data\"")) {
            throw new IOException("AniList error (HTTP " + r.code + ")");
        }
        return new JSONObject(r.body);
    }
}
