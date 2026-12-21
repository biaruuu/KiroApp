package com.biaruuu.kiro.data;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.biaruuu.kiro.BuildConfig;
import com.biaruuu.kiro.core.NativeCore;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.time.LocalDate;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Semaphore;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import okhttp3.Call;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Finds trailers (YouTube ids), best first:
 * <ol>
 *   <li>TMDB: search the title, then read the videos of the match (needs the TMDB key that the
 *       build injects from the TMDB_API_KEY secret).</li>
 *   <li>The trailer AniList already has.</li>
 *   <li>MyAnimeList through the free Jikan API.</li>
 * </ol>
 * The player tries the ids in order, so a video that cannot be embedded just moves on to the next.
 */
public final class TrailerApi {

    private static final String TMDB = "https://api.themoviedb.org/3";
    private static final String JIKAN = "https://api.jikan.moe/v4/anime/";
    private static final ExecutorService POOL = Executors.newCachedThreadPool();

    private static final ConcurrentHashMap<Integer, Integer> TV_IDS = new ConcurrentHashMap<>();

    private TrailerApi() {
    }

    /** TMDB trailers for this anime (empty when there is no key or no match). Runs off-thread. */
    @NonNull
    public static AniListApi.Cancelable findTmdb(
            @NonNull Anime anime, @NonNull AniListApi.Callback<List<String>> callback) {
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        POOL.execute(() -> {
            List<String> ids;
            try {
                ids = fromTmdb(anime, cancelled);
            } catch (Exception e) {
                ids = new ArrayList<>();
            }
            if (!cancelled.get()) {
                callback.onSuccess(ids);
            }
        });
        return () -> cancelled.set(true);
    }

    /**
     * Episodes of this anime's season from TMDB: names, overviews, stills, runtime and air dates.
     * [startDate] is AniList's "2012.07.08" (or "2012.07", "2012", "").
     */
    @NonNull
    public static AniListApi.Cancelable findTmdbEpisodes(
            @NonNull Anime anime,
            @NonNull String startDate,
            @NonNull AniListApi.Callback<List<EpisodeInfo>> callback) {
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        POOL.execute(() -> {
            List<EpisodeInfo> list;
            try {
                list = episodesFromTmdb(anime, startDate, cancelled);
            } catch (Exception e) {
                list = new ArrayList<>();
            }
            if (!cancelled.get()) {
                callback.onSuccess(list);
            }
        });
        return () -> cancelled.set(true);
    }

    private static final ConcurrentHashMap<Integer, TmdbMeta> META = new ConcurrentHashMap<>();

    /** At most 4 TMDB meta lookups at once, so a screen full of cards does not flood the network. */
    private static final Semaphore META_SLOTS = new Semaphore(4);

    /** Title logo, score and age rating from TMDB (EMPTY when there is no key or no match). */
    @NonNull
    public static AniListApi.Cancelable findTmdbMeta(
            @NonNull Anime anime, @NonNull AniListApi.Callback<TmdbMeta> callback) {
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        POOL.execute(() -> {
            TmdbMeta meta;
            try {
                if (META.containsKey(anime.getId())) {
                    meta = META.get(anime.getId());
                } else {
                    META_SLOTS.acquire();
                    try {
                        meta = cancelled.get() ? TmdbMeta.EMPTY : metaFromTmdb(anime, cancelled);
                    } finally {
                        META_SLOTS.release();
                    }
                }
            } catch (Exception e) {
                meta = TmdbMeta.EMPTY;
            }
            if (!cancelled.get()) {
                callback.onSuccess(meta);
            }
        });
        return () -> cancelled.set(true);
    }

    @NonNull
    private static TmdbMeta metaFromTmdb(@NonNull Anime anime, @NonNull AtomicBoolean cancelled)
            throws Exception {
        TmdbMeta cached = META.get(anime.getId());
        if (cached != null) {
            return cached;
        }
        String key = BuildConfig.TMDB_API_KEY;
        if (key == null || key.isEmpty()) {
            return TmdbMeta.EMPTY;
        }
        boolean movie = "MOVIE".equals(anime.getFormat());
        int id = movie ? movieIdFor(anime, key, cancelled) : tvIdFor(anime, key, cancelled);
        if (id <= 0 && !cancelled.get()) {
            // TMDB files some titles the other way round (a TV special as a movie, a movie as a series).
            movie = !movie;
            id = movie ? movieIdFor(anime, key, cancelled) : tvIdFor(anime, key, cancelled);
        }
        if (id <= 0 || cancelled.get()) {
            return TmdbMeta.EMPTY;
        }
        String type = movie ? "movie" : "tv";
        JSONObject d = get(TMDB + "/" + type + "/" + id
                + "?append_to_response=images," + (movie ? "release_dates" : "content_ratings")
                + "&include_image_language=en,ja,zh,ko,null", key);

        // Logo: an English one first, then any (the same rule as the web app).
        String logo = null;
        JSONObject images = d.optJSONObject("images");
        JSONArray logos = images != null ? images.optJSONArray("logos") : null;
        if (logos != null) {
            String any = null;
            for (int i = 0; i < logos.length(); i++) {
                JSONObject l = logos.optJSONObject(i);
                if (l == null || l.optString("file_path", "").isEmpty()) continue;
                if (any == null) any = l.optString("file_path");
                if ("en".equals(l.optString("iso_639_1", ""))) {
                    logo = l.optString("file_path");
                    break;
                }
            }
            if (logo == null) logo = any;
        }
        String plain = images != null ? firstTextless(images.optJSONArray("posters"), 0.0) : null;
        String cardArt = images != null ? bestEnglish(images.optJSONArray("posters")) : null;
        // Keep the full-resolution portrait separate from the lighter card images.
        String art = plain != null ? plain : d.isNull("poster_path") ? null : d.optString("poster_path", null);
        String cert = movie ? movieCertification(d) : tvCertification(d);
        TmdbMeta meta = new TmdbMeta(
                logo != null ? "https://image.tmdb.org/t/p/w500" + logo : null,
                d.optDouble("vote_average", 0.0),
                cert,
                art == null ? null : "https://image.tmdb.org/t/p/original" + art,
                cardArt == null ? null : "https://image.tmdb.org/t/p/w500" + cardArt,
                plain == null ? null : "https://image.tmdb.org/t/p/w500" + plain);
        META.put(anime.getId(), meta);
        Catalog.noteMeta(anime.getId(), meta);
        return meta;
    }

    /** The best-voted English poster (the title is drawn into it), or null. */
    @Nullable
    private static String bestEnglish(@Nullable JSONArray list) {
        if (list == null) return null;
        String best = null;
        double bestVote = -1;
        for (int i = 0; i < list.length(); i++) {
            JSONObject o = list.optJSONObject(i);
            if (o == null || o.optString("file_path", "").isEmpty()) continue;
            if (!"en".equals(o.optString("iso_639_1", ""))) continue;
            double v = o.optDouble("vote_average", 0.0);
            if (v > bestVote) { bestVote = v; best = o.optString("file_path"); }
        }
        return best;
    }

    /** The best-voted image with no language (so no text drawn in it), or null. */
    @Nullable
    private static String firstTextless(@Nullable JSONArray list, double minVote) {
        if (list == null) return null;
        String best = null;
        double bestVote = -1;
        for (int i = 0; i < list.length(); i++) {
            JSONObject o = list.optJSONObject(i);
            if (o == null || o.optString("file_path", "").isEmpty()) continue;
            if (!o.isNull("iso_639_1") && !o.optString("iso_639_1", "").isEmpty()) continue;
            double v = o.optDouble("vote_average", 0.0);
            if (v >= minVote && v > bestVote) { bestVote = v; best = o.optString("file_path"); }
        }
        return best;
    }

    @Nullable
    private static String tvCertification(JSONObject d) {
        JSONObject ratings = d.optJSONObject("content_ratings");
        JSONArray results = ratings != null ? ratings.optJSONArray("results") : null;
        return pickCertification(results, "rating");
    }

    @Nullable
    private static String movieCertification(JSONObject d) {
        JSONObject dates = d.optJSONObject("release_dates");
        JSONArray results = dates != null ? dates.optJSONArray("results") : null;
        if (results == null) return null;
        // Flatten to [{iso_3166_1, certification}] so the same picker works.
        JSONArray flat = new JSONArray();
        for (int i = 0; i < results.length(); i++) {
            JSONObject r = results.optJSONObject(i);
            JSONArray rd = r != null ? r.optJSONArray("release_dates") : null;
            if (rd == null) continue;
            for (int j = 0; j < rd.length(); j++) {
                JSONObject x = rd.optJSONObject(j);
                if (x != null && !x.optString("certification", "").isEmpty()) {
                    try {
                        flat.put(new JSONObject().put("iso_3166_1", r.optString("iso_3166_1"))
                                .put("certification", x.optString("certification")));
                    } catch (Exception ignored) {
                        // skip
                    }
                    break;
                }
            }
        }
        return pickCertification(flat, "certification");
    }

    /** India first (U/A 13+ style), then the US, then anything; US ratings are mapped to that style. */
    @Nullable
    private static String pickCertification(@Nullable JSONArray results, String field) {
        if (results == null) return null;
        String in = null, us = null, other = null;
        for (int i = 0; i < results.length(); i++) {
            JSONObject r = results.optJSONObject(i);
            if (r == null) continue;
            String v = r.optString(field, "").trim();
            if (v.isEmpty() || "NR".equals(v)) continue;
            String country = r.optString("iso_3166_1", "");
            if ("IN".equals(country) && in == null) in = v;
            else if ("US".equals(country) && us == null) us = v;
            else if (other == null) other = v;
        }
        if (in != null) return in;
        String v = us != null ? us : other;
        return v == null ? null : styleCertification(v);
    }

    private static String styleCertification(String v) {
        switch (v.toUpperCase(Locale.ROOT)) {
            case "TV-MA": case "R": case "NC-17": case "18+": return "A 18+";
            case "TV-14": case "PG-13": return "U/A 13+";
            case "TV-PG": case "PG": return "U/A 7+";
            case "TV-G": case "TV-Y": case "TV-Y7": case "G": return "U";
            default: return v;
        }
    }

    /** MyAnimeList trailer through Jikan (empty list when none). Runs off-thread. */
    @NonNull
    public static AniListApi.Cancelable findJikan(
            int malId, @NonNull AniListApi.Callback<List<String>> callback) {
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        POOL.execute(() -> {
            List<String> ids = new ArrayList<>();
            try {
                String id = malId > 0 ? fromJikan(malId) : null;
                if (id != null) {
                    ids.add(id);
                }
            } catch (Exception ignored) {
                // No MAL trailer.
            }
            if (!cancelled.get()) {
                callback.onSuccess(ids);
            }
        });
        return () -> cancelled.set(true);
    }

    // ---------------------------------------------------------------------------------------
    // TMDB episodes
    // ---------------------------------------------------------------------------------------

    @Nullable
    private static LocalDate parseStart(@NonNull String s) {
        try {
            String[] p = s.trim().split("\\.");
            if (p.length == 3) {
                return LocalDate.of(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
            }
            if (p.length == 2) {
                return LocalDate.of(Integer.parseInt(p[0]), Integer.parseInt(p[1]), 1);
            }
            if (p.length == 1 && !p[0].isEmpty()) {
                return LocalDate.of(Integer.parseInt(p[0]), 1, 1);
            }
        } catch (Exception ignored) {
            // Unknown start date.
        }
        return null;
    }

    @Nullable
    private static LocalDate parseIso(@Nullable String s) {
        try {
            return s == null || s.length() < 10 ? null : LocalDate.parse(s.substring(0, 10));
        } catch (Exception e) {
            return null;
        }
    }

    /** TMDB id of the series this anime belongs to (later seasons are matched without a year). */
    private static int tvIdFor(@NonNull Anime anime, @NonNull String key, @NonNull AtomicBoolean cancelled)
            throws Exception {
        Integer cached = TV_IDS.get(anime.getId());
        if (cached != null) {
            return cached;
        }
        Set<String> titles = searchTitles(anime);
        final List<String> known = new ArrayList<>(titles);
        for (String title : titles) {
            if (cancelled.get()) {
                break;
            }
            String url = TMDB + "/search/tv?query=" + URLEncoder.encode(title, "UTF-8")
                    + "&include_adult=false";
            JSONObject match = pickMatch(get(url, key), known);
            if (match != null) {
                TV_IDS.put(anime.getId(), match.optInt("id"));
                return match.optInt("id");
            }
        }
        return 0;
    }

    /** TMDB id of the movie, 0 when there is no match. */
    private static int movieIdFor(@NonNull Anime anime, @NonNull String key, @NonNull AtomicBoolean cancelled)
            throws Exception {
        Integer cached = MOVIE_IDS.get(anime.getId());
        if (cached != null) {
            return cached;
        }
        Set<String> titles = searchTitles(anime);
        final List<String> known = new ArrayList<>(titles);
        for (String title : titles) {
            if (cancelled.get()) {
                break;
            }
            JSONObject m = pickMatch(get(TMDB + "/search/movie?query=" + URLEncoder.encode(title, "UTF-8")
                    + "&include_adult=false", key), known);
            if (m != null) {
                MOVIE_IDS.put(anime.getId(), m.optInt("id"));
                return m.optInt("id");
            }
        }
        return 0;
    }

    private static final ConcurrentHashMap<Integer, Integer> MOVIE_IDS = new ConcurrentHashMap<>();

    private static final java.util.regex.Pattern SEASON_TAIL = java.util.regex.Pattern.compile(
            "(?i)\\s*[:\\-\u2013]?\\s*(\\d+(st|nd|rd|th)\\s+season|season\\s*\\d+|part\\s*\\d+|cour\\s*\\d+"
                    + "|(the\\s+)?final\\s+season|(second|third|fourth)\\s+season)\\b.*$");

    /**
     * Every title AniList gives (English, romaji, native), then the same titles without a "2nd Season" / "Part 2"
     * tail, because TMDB lists a series once under its base name.
     */
    @NonNull
    private static Set<String> searchTitles(@NonNull Anime anime) {
        Set<String> titles = new LinkedHashSet<>();
        addTitle(titles, anime.getTitleEnglish());
        addTitle(titles, anime.getTitleRomaji());
        addTitle(titles, anime.getTitleNative());
        for (String t : new ArrayList<>(titles)) {
            String base = SEASON_TAIL.matcher(t).replaceAll("").trim();
            if (base.length() >= 3 && !base.equals(t)) {
                titles.add(base);
            }
        }
        return titles;
    }

    @NonNull
    private static List<EpisodeInfo> episodesFromTmdb(
            @NonNull Anime anime, @NonNull String startDate, @NonNull AtomicBoolean cancelled)
            throws Exception {
        List<EpisodeInfo> out = new ArrayList<>();
        String key = BuildConfig.TMDB_API_KEY;
        if (key == null || key.isEmpty() || "MOVIE".equals(anime.getFormat())) {
            return out;
        }
        int tvId = tvIdFor(anime, key, cancelled);
        if (tvId == 0 || cancelled.get()) {
            return out;
        }
        LocalDate start = parseStart(startDate);

        // A sequel without a reliable start date must not inherit season one's metadata.
        if (start == null || startDate.length() < 7 || "OVA".equals(anime.getFormat())
                || "SPECIAL".equals(anime.getFormat())) return out;
        JSONArray seasons = get(TMDB + "/tv/" + tvId, key).optJSONArray("seasons");
        java.util.TreeMap<Integer, JSONObject> candidates = new java.util.TreeMap<>();
        java.util.Map<Integer, LocalDate> airs = new java.util.HashMap<>();
        int chosen = -1;
        LocalDate chosenDate = null;
        for (int i = 0; seasons != null && i < seasons.length(); i++) {
            JSONObject sn = seasons.optJSONObject(i);
            if (sn == null || sn.optInt("season_number") <= 0) continue;
            LocalDate air = parseIso(sn.optString("air_date", null));
            if (air == null) continue;
            int season = sn.optInt("season_number");
            candidates.put(season, sn);
            airs.put(season, air);
            if (!air.isAfter(start.plusDays(14)) && (chosenDate == null || air.isAfter(chosenDate))) {
                chosen = season;
                chosenDate = air;
            }
        }
        if (chosen < 0) {
            // TMDB may date a season a little after the AniList start: take the closest one within two months.
            long bestGap = 61;
            for (java.util.Map.Entry<Integer, LocalDate> en : airs.entrySet()) {
                long gap = Math.abs(java.time.temporal.ChronoUnit.DAYS.between(start, en.getValue()));
                if (gap < bestGap) {
                    bestGap = gap;
                    chosen = en.getKey();
                    chosenDate = en.getValue();
                }
            }
        }
        if (chosen < 0 || cancelled.get()) return out;

        // Only combine consecutive provider seasons when their counts exactly partition a
        // finished AniList entry. Never assume that another TMDB season belongs to this ID.
        int total = anime.getEpisodes();
        int last = chosen;
        int sum = candidates.get(chosen).optInt("episode_count");
        if ("FINISHED".equals(anime.getStatus()) && total > sum && sum > 0
                && !chosenDate.isBefore(start.minusDays(14))) {
            for (int n = chosen + 1; candidates.containsKey(n) && sum < total; n++) {
                int count = candidates.get(n).optInt("episode_count");
                if (count <= 0) break;
                sum += count;
                if (sum == total) last = n;
            }
        }
        int limit = total > 0 ? total : Integer.MAX_VALUE;
        int number = 0;
        LocalDate previous = null;
        for (int season = chosen; season <= last && number < limit; season++) {
            if (cancelled.get()) return new ArrayList<>();
            JSONArray eps = get(TMDB + "/tv/" + tvId + "/season/" + season + "?language=en-US", key).optJSONArray("episodes");
            java.util.Map<Integer, String> fallbackPlot = fallbackOverviews(tvId, season, eps, key);
            if (eps == null || (last != chosen && eps.length() != candidates.get(season).optInt("episode_count"))) {
                return new ArrayList<>();
            }
            int firstNumber = 0;
            int base = number;
            for (int i = 0; i < eps.length() && number < limit; i++) {
                JSONObject e = eps.optJSONObject(i);
                if (e == null) continue;
                int providerNumber = e.optInt("episode_number");
                if (providerNumber < 1) continue;
                LocalDate air = parseIso(e.optString("air_date", null));
                if (last != chosen && (providerNumber != i + 1 || air == null ||
                        (previous != null && air.isBefore(previous)))) return new ArrayList<>();
                // A split cour may start part-way through the provider's season.
                if (air != null && air.isBefore(start.minusDays(14))) continue;
                if (firstNumber == 0) {
                    if (season == chosen && air != null && air.isAfter(start.plusDays(31))) return new ArrayList<>();
                    firstNumber = providerNumber;
                }
                if (air != null) previous = air;
                number = base + providerNumber - firstNumber + 1;
                if (number < 1 || number > limit) continue;
                String name = e.isNull("name") ? "" : e.optString("name", "").trim();
                if (name.matches("(?i)episode\\s*\\d+")) name = "";
                String still = e.isNull("still_path") ? "" : e.optString("still_path", "");
                String overview = e.isNull("overview") ? "" : e.optString("overview", "").trim();
                if (overview.isEmpty()) {
                    String alt = fallbackPlot.get(providerNumber);
                    if (alt != null) overview = alt;
                }
                out.add(new EpisodeInfo(number, name.isEmpty() ? null : name,
                        still.isEmpty() ? null : "https://image.tmdb.org/t/p/w500" + still,
                        e.isNull("runtime") ? 0 : e.optInt("runtime"),
                        air == null ? null : String.format(Locale.US, "%04d.%02d.%02d",
                                air.getYear(), air.getMonthValue(), air.getDayOfMonth()),
                        overview.isEmpty() ? null : overview, season, e.optInt("id"), providerNumber));
            }
        }
        return out;
    }

    /**
     * TMDB only has an English plot for some episodes. For the ones left blank, the Japanese plot of the same season
     * is better than an empty box. Keyed by the provider's episode number; empty when nothing is missing.
     */
    @NonNull
    private static java.util.Map<Integer, String> fallbackOverviews(
            int tvId, int season, @Nullable JSONArray english, @NonNull String key) {
        java.util.Map<Integer, String> out = new java.util.HashMap<>();
        boolean blank = false;
        for (int i = 0; english != null && i < english.length(); i++) {
            JSONObject e = english.optJSONObject(i);
            if (e != null && (e.isNull("overview") || e.optString("overview", "").trim().isEmpty())) {
                blank = true;
                break;
            }
        }
        if (!blank) return out;
        try {
            JSONArray alt = get(TMDB + "/tv/" + tvId + "/season/" + season + "?language=ja-JP", key).optJSONArray("episodes");
            for (int i = 0; alt != null && i < alt.length(); i++) {
                JSONObject e = alt.optJSONObject(i);
                if (e == null || e.isNull("overview")) continue;
                String o = e.optString("overview", "").trim();
                if (!o.isEmpty()) out.put(e.optInt("episode_number"), o);
            }
        } catch (Exception ignored) {
            // The English text (or nothing) stays.
        }
        return out;
    }

    // ---------------------------------------------------------------------------------------
    // TMDB
    // ---------------------------------------------------------------------------------------

    @NonNull
    private static List<String> fromTmdb(@NonNull Anime anime, @NonNull AtomicBoolean cancelled)
            throws Exception {
        String key = BuildConfig.TMDB_API_KEY;
        if (key == null || key.isEmpty()) {
            return new ArrayList<>();
        }
        boolean movie = "MOVIE".equals(anime.getFormat());
        String type = movie ? "movie" : "tv";

        Set<String> titles = searchTitles(anime);
        final List<String> known = new ArrayList<>(titles);

        int year = anime.getSeasonYear();
        for (String title : titles) {
            if (cancelled.get()) {
                break;
            }
            // Try with the year first for a precise match, then without it.
            for (int attempt = 0; attempt < 2; attempt++) {
                if (attempt == 0 && year <= 0) {
                    continue;
                }
                String url = TMDB + "/search/" + type + "?query=" + URLEncoder.encode(title, "UTF-8")
                        + "&include_adult=false";
                if (attempt == 0) {
                    url += (movie ? "&year=" : "&first_air_date_year=") + year;
                }
                JSONObject match = pickMatch(get(url, key), known);
                if (match == null) {
                    continue;
                }
                List<String> videos = videosOf(type, match.optInt("id"), key);
                if (!videos.isEmpty()) {
                    return videos;
                }
            }
        }
        return new ArrayList<>();
    }

    private static void addTitle(Set<String> out, @Nullable String title) {
        if (title != null && !title.trim().isEmpty()) {
            out.add(title.trim());
        }
    }

    /**
     * Best animation result by title similarity (scored in Rust). Rejects weak matches so a
     * trailer from a different show is never used.
     */
    @Nullable
    private static JSONObject pickMatch(@NonNull JSONObject search, @NonNull List<String> known) {
        JSONArray results = search.optJSONArray("results");
        JSONObject best = null;
        int bestScore = 0;
        JSONObject other = null;
        int otherScore = 0;
        for (int i = 0; results != null && i < results.length() && i < 20; i++) {
            JSONObject r = results.optJSONObject(i);
            if (r == null) {
                continue;
            }
            boolean animation = false;
            JSONArray genres = r.optJSONArray("genre_ids");
            for (int g = 0; genres != null && g < genres.length(); g++) {
                if (genres.optInt(g) == 16) {
                    animation = true;
                }
            }
            String lang = r.optString("original_language", "");
            boolean asian = "ja".equals(lang) || "zh".equals(lang) || "ko".equals(lang);
            if (!animation && !asian) {
                continue;
            }
            int score = 0;
            for (String field : new String[] {"name", "original_name", "title", "original_title"}) {
                String candidate = r.optString(field, "");
                for (String title : known) {
                    score = Math.max(score, NativeCore.similarity(title, candidate));
                }
            }
            if (animation && score > bestScore) {
                bestScore = score;
                best = r;
            } else if (!animation && score > otherScore) {
                // Some anime are not tagged "Animation" on TMDB; only a near-exact title is trusted then.
                otherScore = score;
                other = r;
            }
        }
        if (bestScore >= 50) return best;
        return otherScore >= 90 ? other : null;
    }

    /** YouTube trailers of one TMDB title, ordered: official trailers, trailers, then the rest. */
    @NonNull
    private static List<String> videosOf(@NonNull String type, int tmdbId, @NonNull String key)
            throws Exception {
        String url = TMDB + "/" + type + "/" + tmdbId + "/videos?include_video_language=en,ja,null";
        JSONArray results = get(url, key).optJSONArray("results");
        List<String> official = new ArrayList<>();
        List<String> trailers = new ArrayList<>();
        List<String> others = new ArrayList<>();
        for (int i = 0; results != null && i < results.length(); i++) {
            JSONObject v = results.optJSONObject(i);
            if (v == null || !"YouTube".equals(v.optString("site"))) {
                continue;
            }
            String name = v.optString("name", "").toLowerCase(Locale.ROOT);
            String id = v.optString("key", "");
            if (id.isEmpty() || name.contains("short") || name.contains("clip")) {
                continue;
            }
            boolean trailer = "Trailer".equals(v.optString("type"));
            if (trailer && v.optBoolean("official")) {
                official.add(id);
            } else if (trailer) {
                trailers.add(id);
            } else {
                others.add(id);
            }
        }
        List<String> all = new ArrayList<>(official);
        all.addAll(trailers);
        all.addAll(others);
        return all.size() > 4 ? new ArrayList<>(all.subList(0, 4)) : all;
    }

    @NonNull
    private static JSONObject get(@NonNull String url, @NonNull String key) throws Exception {
        Request.Builder rb = new Request.Builder().header("Accept", "application/json");
        // A v4 "read access token" is a long JWT; a v3 key is 32 hex characters.
        if (key.length() > 60) {
            rb.url(url) .header("Authorization", "Bearer " + key);
        } else {
            rb.url(url + (url.contains("?") ? "&" : "?") + "api_key=" + key);
        }
        long ttl = url.contains("/season/") || url.matches(".*/tv/[0-9]+$")
                ? 10 * 60_000L : 6 * 60 * 60_000L;
        return ApiDiskCache.metadata(url, ttl, () -> fetch(rb.build()));
    }

    // ---------------------------------------------------------------------------------------
    // Jikan (MyAnimeList)
    // --------------------------------------------------------------------------------------- n

    @Nullable
    private static String fromJikan(int malId) throws Exception {
        JSONObject root = fetch(new Request.Builder()
                .url(JIKAN + malId)
                .header("Accept", "application/json")
                .build());
        JSONObject data = root.optJSONObject("data");
        JSONObject trailer = data != null ? data.optJSONObject("trailer") : null;
        if (trailer == null || trailer.isNull("youtube_id")) {
            return null;
        }
        String id = trailer.optString("youtube_id", "");
        return id.isEmpty() ? null : id;
    }

    @NonNull
    private static JSONObject fetch(@NonNull Request request) throws Exception {
        Call call = HttpClientProvider.get().newCall(request);
        try (Response r = call.execute()) {
            if (!r.isSuccessful()) {
                throw new IOException("HTTP " + r.code());
            }
            ResponseBody body = r.body();
            return new JSONObject(body != null ? body.string() : "{}");
        }
    }
}
