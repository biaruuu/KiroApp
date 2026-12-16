package com.biaruuu.kiro.data;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Episode names, air dates and thumbnails from MyAnimeList (Jikan). Every season has its own MAL
 * entry, so the list always matches the season being viewed.
 */
public final class EpisodeApi {

    private static final String BASE = "https://api.jikan.moe/v4/anime/";
    private static final ExecutorService POOL = Executors.newCachedThreadPool();

    private EpisodeApi() {
    }

    @NonNull
    public static AniListApi.Cancelable load(
            int malId, @NonNull AniListApi.Callback<List<EpisodeInfo>> callback) {
        return load(malId, null, callback);
    }

    @NonNull
    public static AniListApi.Cancelable load(int malId,
            @Nullable java.util.function.Consumer<List<EpisodeInfo>> onFirstPage,
            @NonNull AniListApi.Callback<List<EpisodeInfo>> callback) {
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        POOL.execute(() -> {
            try {
                // Names and thumbnails are separate lists on MAL; fetch both at once.
                final Map<Integer, String> thumbs = new HashMap<>();
                Thread thumbThread = new Thread(() -> {
                    try {
                        pages(malId + "/videos/episodes", 4, cancelled, null, item -> {
                            JSONObject jpg = item.optJSONObject("images") != null
                                    ? item.optJSONObject("images").optJSONObject("jpg") : null;
                            String url = jpg != null && !jpg.isNull("image_url") ? jpg.optString("image_url", "") : "";
                            if (!url.isEmpty()) {
                                synchronized (thumbs) {
                                    thumbs.put(item.optInt("mal_id"), url);
                                }
                            }
                        });
                    } catch (Exception ignored) {
                        // Thumbnails are optional.
                    }
                });
                thumbThread.start();

                List<EpisodeInfo> names = new ArrayList<>();
                pages(malId + "/episodes", 20, cancelled, () -> {
                    if (onFirstPage != null && !cancelled.get() && !names.isEmpty()) {
                        onFirstPage.accept(withThumbnails(names, thumbs));
                    }
                }, item -> {
                    String aired = item.isNull("aired") ? "" : item.optString("aired", "");
                    String date = aired.length() >= 10 ? aired.substring(0, 10).replace('-', '.') : null;
                    String title = item.isNull("title") ? null : clean(item.optString("title", null));
                    names.add(new EpisodeInfo(item.optInt("mal_id"), title, null, 0, date));
                });
                if (cancelled.get()) return;
                thumbThread.join(8000);
                if (!cancelled.get()) callback.onSuccess(withThumbnails(names, thumbs));
            } catch (Exception e) {
                if (!cancelled.get()) {
                    callback.onError(e);
                }
            }
        });
        return () -> cancelled.set(true);
    }

    /** The MyAnimeList plot of one episode ("" when there is none); used when TMDB has no description. */
    @NonNull
    public static AniListApi.Cancelable synopsis(
            int malId, int episode, @NonNull AniListApi.Callback<String> callback) {
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        POOL.execute(() -> {
            String text = "";
            try {
                String url = BASE + malId + "/episodes/" + episode;
                JSONObject data = ApiDiskCache.metadata(url, 6 * 60 * 60_000L, () -> fetch(url)).optJSONObject("data");
                if (data != null && !data.isNull("synopsis")) {
                    text = data.optString("synopsis", "").trim()
                            .replaceAll("(?is)\\s*\\[?\\(?(Source|Written by)[^\\]\\)]*[\\]\\)]?\\s*$", "").trim();
                }
            } catch (Exception ignored) {
                // No plot is shown.
            }
            if (!cancelled.get()) {
                callback.onSuccess(text);
            }
        });
        return () -> cancelled.set(true);
    }

    private static List<EpisodeInfo> withThumbnails(List<EpisodeInfo> names, Map<Integer, String> thumbs) {
        List<EpisodeInfo> result = new ArrayList<>(names.size());
        synchronized (thumbs) {
            for (EpisodeInfo ep : names) {
                result.add(new EpisodeInfo(ep.getNumber(), ep.getTitle(), thumbs.get(ep.getNumber()), 0, ep.getAirDate()));
            }
        }
        return result;
    }

    /** MAL uses "Episode 4" as a placeholder name; treat that as no name. */
    @Nullable
    private static String clean(@Nullable String title) {
        if (title == null) {
            return null;
        }
        String t = title.trim();
        return t.isEmpty() || t.matches("(?i)episode\\s*\\d+") ? null : t;
    }

    private interface ItemSink {
        void accept(JSONObject item);
    }

    private static void pages(String path, int maxPages, AtomicBoolean cancelled, @Nullable Runnable firstPage, ItemSink sink)
            throws Exception {
        for (int page = 1; page <= maxPages && !cancelled.get(); page++) {
            String url = BASE + path + "?page=" + page;
            boolean later = page > 1;
            JSONObject root = ApiDiskCache.metadata(url, 10 * 60_000L, () -> {
                if (later) Thread.sleep(400); // Pace network calls only, never disk hits.
                return fetch(url);
            });
            JSONArray data = root.optJSONArray("data");
            for (int i = 0; data != null && i < data.length(); i++) {
                JSONObject item = data.optJSONObject(i);
                if (item != null) {
                    sink.accept(item);
                }
            }
            if (page == 1 && firstPage != null) firstPage.run();
            JSONObject pagination = root.optJSONObject("pagination");
            if (pagination == null || !pagination.optBoolean("has_next_page")) {
                return;
            }
        }
    }

    private static JSONObject fetch(String url) throws Exception {
        for (int attempt = 0; ; attempt++) {
            Request request = new Request.Builder().url(url).header("Accept", "application/json").build();
            try (Response r = HttpClientProvider.get().newCall(request).execute()) {
                if (r.code() == 429 && attempt < 2) {
                    Thread.sleep(1200);
                    continue;
                }
                if (!r.isSuccessful()) {
                    throw new IOException("HTTP " + r.code());
                }
                ResponseBody b = r.body();
                return new JSONObject(b != null ? b.string() : "{}");
            }
        }
    }
}
