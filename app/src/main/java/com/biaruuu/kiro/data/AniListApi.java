package com.biaruuu.kiro.data;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.Call;
import okhttp3.MediaType;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Client for the public AniList GraphQL API (https://graphql.anilist.co).
 *
 * All calls are asynchronous: they return immediately with a {@link Cancelable} and report
 * back through a {@link Callback} on a background thread.
 */
public final class AniListApi {

    /** Receives the outcome of an API call. Exactly one of the two methods is called. */
    public interface Callback<T> {
        void onSuccess(@NonNull T result);

        void onError(@NonNull Exception error);
    }

    /** Handle used to abort an in-flight request. */
    public interface Cancelable {
        void cancel();
    }

    private interface Parser<T> {
        T parse(JSONObject data) throws JSONException, IOException;
    }

    private static final String ENDPOINT = "https://graphql.anilist.co";
    private static final MediaType JSON_TYPE = MediaType.get("application/json; charset=utf-8");
    private static final int SEARCH_PAGE_SIZE = 24;
    private static final int HERO_COUNT = 6;
    private static final int TRENDING_COUNT = 10;
    private static final int ROW_SIZE = 16;

    private static final String MEDIA_FIELDS =
            "fragment M on Media {"
                    + " id idMal"
                    + " title { romaji english native }"
                    + " coverImage { extraLarge large color }"
                    + " bannerImage"
                    + " description"
                    + " averageScore"
                    + " episodes"
                    + " format"
                    + " seasonYear"
                    + " genres"
                    + " status"
                    + " }";

    private static String rowQuery(String alias, int perPage, String mediaArgs) {
        return alias + ": Page(page: 1, perPage: " + perPage + ") {"
                + " media(type: ANIME, " + mediaArgs + ", isAdult: false) { ...M } }";
    }

    private static final String HOME_QUERY =
            "query Home($season: MediaSeason, $seasonYear: Int) { "
                    + rowQuery("trending", TRENDING_COUNT, "status_in: [RELEASING, FINISHED], sort: TRENDING_DESC")
                    .replace("...M }", "...M nextAiringEpisode { episode } tags { name rank isMediaSpoiler } }") + " "
                    + rowQuery("season", ROW_SIZE,
                    "season: $season, seasonYear: $seasonYear, sort: POPULARITY_DESC") + " "
                    + rowQuery("popular", ROW_SIZE, "sort: POPULARITY_DESC") + " "
                    + rowQuery("topRated", ROW_SIZE, "sort: SCORE_DESC") + " "
                    + rowQuery("sports", ROW_SIZE, "genre: \"Sports\", sort: POPULARITY_DESC") + " "
                    + rowQuery("romance", ROW_SIZE, "genre: \"Romance\", sort: TRENDING_DESC") + " "
                    + rowQuery("scifi", ROW_SIZE, "genre: \"Sci-Fi\", sort: POPULARITY_DESC") + " "
                    + rowQuery("fantasy", ROW_SIZE, "genre: \"Fantasy\", sort: POPULARITY_DESC") + " "
                    + rowQuery("upcoming", ROW_SIZE,
                    "status: NOT_YET_RELEASED, sort: POPULARITY_DESC")
                    + " } "
                    + MEDIA_FIELDS;

    private static final String HOME_MORE_A =
            "query HomeMoreA { "
                    + rowQuery("fresh", ROW_SIZE, "status: RELEASING, sort: TRENDING_DESC") + " "
                    + rowQuery("binge", ROW_SIZE, "status: FINISHED, episodes_greater: 11, sort: SCORE_DESC") + " "
                    + rowQuery("action", ROW_SIZE, "genre: \"Action\", sort: TRENDING_DESC") + " "
                    + rowQuery("comedy", ROW_SIZE, "genre: \"Comedy\", sort: TRENDING_DESC") + " "
                    + rowQuery("adventure", ROW_SIZE, "genre: \"Adventure\", sort: POPULARITY_DESC") + " "
                    + rowQuery("drama", ROW_SIZE, "genre: \"Drama\", sort: POPULARITY_DESC") + " "
                    + rowQuery("mystery", ROW_SIZE, "genre: \"Mystery\", sort: POPULARITY_DESC")
                    + " } "
                    + MEDIA_FIELDS;

    private static final String HOME_MORE_B =
            "query HomeMoreB { "
                    + rowQuery("slice", ROW_SIZE, "genre: \"Slice of Life\", sort: POPULARITY_DESC") + " "
                    + rowQuery("supernatural", ROW_SIZE, "genre: \"Supernatural\", sort: POPULARITY_DESC") + " "
                    + rowQuery("mecha", ROW_SIZE, "genre: \"Mecha\", sort: POPULARITY_DESC") + " "
                    + rowQuery("music", ROW_SIZE, "genre: \"Music\", sort: POPULARITY_DESC") + " "
                    + rowQuery("isekai", ROW_SIZE, "tag: \"Isekai\", sort: POPULARITY_DESC") + " "
                    + rowQuery("psych", ROW_SIZE, "genre: \"Psychological\", sort: POPULARITY_DESC") + " "
                    + rowQuery("horror", ROW_SIZE, "genre: \"Horror\", sort: POPULARITY_DESC")
                    + " } "
                    + MEDIA_FIELDS;

    private static final String SEARCH_QUERY =
            "query Search($search: String, $genre: String, $page: Int, $perPage: Int,"
                    + " $sort: [MediaSort], $statusIn: [MediaStatus], $formatIn: [MediaFormat],"
                    + " $season: MediaSeason, $seasonYear: Int) {"
                    + " Page(page: $page, perPage: $perPage) {"
                    + " pageInfo { hasNextPage total }"
                    + " media(type: ANIME, search: $search, genre: $genre, sort: $sort,"
                    + " status_in: $statusIn, format_in: $formatIn, season: $season, seasonYear: $seasonYear,"
                    + " isAdult: false) { ...M } } } "
                    + MEDIA_FIELDS;

    private static final String GENRE_QUERY =
            "query Genre($page:Int,$genres:[String],$tags:[String],$sort:[MediaSort],"
                    + " $formats:[MediaFormat],$ids:[Int]) { Page(page:$page,perPage:24) {"
                    + " pageInfo { hasNextPage }"
                    + " media(type:ANIME,isAdult:false,status_in:[RELEASING,FINISHED],"
                    + " genre_in:$genres,tag_in:$tags,sort:$sort,format_in:$formats,id_in:$ids)"
                    + " { ...M tags { name rank isMediaSpoiler } } } } "
                    + MEDIA_FIELDS;

    private static final String NEW_EPISODES_QUERY =
            "query NewEpisodes($page: Int, $perPage: Int, $from: Int, $to: Int) {"
                    + " Page(page: $page, perPage: $perPage) {"
                    + " pageInfo { hasNextPage }"
                    + " airingSchedules(airingAt_greater: $from, airingAt_lesser: $to, sort: TIME_DESC) {"
                    + " airingAt episode media { ...M isAdult tags { name rank isMediaSpoiler } } } } } "
                    + MEDIA_FIELDS;

    // Requests may now wait in AniListGate's line, so the pool must not be a small fixed one.
    private static final java.util.concurrent.ExecutorService IO =
            java.util.concurrent.Executors.newCachedThreadPool();
    /** Lists may be 30 minutes old, search answers 15, the details page 30 (saved copies up to 7 days when AniList is busy). */
    static final long LIST_TTL_MS = 30 * 60 * 1000L;
    private static final long SEARCH_TTL_MS = 15 * 60 * 1000L;
    private static final long DETAIL_TTL_MS = 30 * 60 * 1000L;
    private static final long STALE_TTL_MS = 7L * 24 * 60 * 60 * 1000L;

    private static final String DETAIL_QUERY =
            "query Detail($id: Int) { Media(id: $id, type: ANIME) {"
                    + " id idMal"
                    + " title { romaji english native }"
                    + " coverImage { extraLarge large color }"
                    + " bannerImage description averageScore episodes duration format status"
                    + " seasonYear genres tags { name rank isMediaSpoiler }"
                    + " startDate { year month day }"
                    + " trailer { id site }"
                    + " studios(isMain: true) { nodes { name } }"
                    + " stats { scoreDistribution { amount } }"
                    + " nextAiringEpisode { episode airingAt }"
                    + " streamingEpisodes { title thumbnail }"
                    + " airingSchedule(perPage: 100) { nodes { episode airingAt } }"
                    + " relations { edges { relationType node { id type format title { romaji english } } } }"
                    + " recommendations(perPage: 18, sort: RATING_DESC) { nodes { mediaRecommendation { ...M } } }"
                    + " characters(sort: [ROLE, RELEVANCE], perPage: 6) {"
                    + " edges { node { name { full } }"
                    + " voiceActors(language: JAPANESE, sort: RELEVANCE) { name { full } } } }"
                    + " staff(sort: RELEVANCE, perPage: 25) { edges { role node { name { full } } } }"
                    + " } } "
                    + MEDIA_FIELDS;

    private static final Pattern EPISODE_TITLE =
            Pattern.compile("^(?:Episode|Ep\\.?|E)\\s*(\\d+)\\s*[-\u2013:.]*\\s*(.*)$",
                    Pattern.CASE_INSENSITIVE);

    private AniListApi() {
    }

    /**
     * Loads the Home screen content: trending anime for the hero plus the poster rows.
     *
     * @param season     AniList season name, e.g. "FALL"
     * @param seasonYear calendar year of that season
     */
    @NonNull
    public static Cancelable loadHome(
            @NonNull String season, int seasonYear, @NonNull Callback<HomeContent> callback) {
        JSONObject variables = new JSONObject();
        try {
            variables.put("season", season);
            variables.put("seasonYear", seasonYear);
        } catch (JSONException e) {
            callback.onError(e);
            return () -> { };
        }

        return post(HOME_QUERY, variables, data -> {
            List<Anime> trending = mediaList(data, "trending");
            List<Anime> hero = new ArrayList<>();
            for (Anime anime : trending) {
                if (anime.getHeroUrl() != null && hero.size() < HERO_COUNT) {
                    hero.add(anime);
                }
            }

            List<HomeSection> sections = new ArrayList<>();
            // Ranked "Top 10" row, right under the hero.
            if (!trending.isEmpty()) {
                sections.add(new HomeSection("Trending Now", trending, true));
            }
            addSection(sections, "Airing This Season", mediaList(data, "season"));
            addSection(sections, "Popular Right Now", mediaList(data, "popular"));
            addSection(sections, "Can't Hide My Feelings for You!", mediaList(data, "romance"));
            addSection(sections, "Fierce Competition in a Match", mediaList(data, "sports"));
            addSection(sections, "It's Beyond Imagination", mediaList(data, "scifi"));
            addSection(sections, "Magical Worlds You Can't Resist", mediaList(data, "fantasy"));
            addSection(sections, "Top Rated of All Time", mediaList(data, "topRated"));
            addSection(sections, "Coming Soon", mediaList(data, "upcoming"));

            if (hero.isEmpty() && sections.isEmpty()) {
                throw new IOException("AniList returned no anime. Please try again.");
            }
            Map<Integer, Integer> aired = new HashMap<>();
            JSONObject page = data.optJSONObject("trending");
            JSONArray media = page != null ? page.optJSONArray("media") : null;
            for (int i = 0; media != null && i < media.length(); i++) {
                JSONObject entry = media.optJSONObject(i);
                JSONObject next = entry != null ? entry.optJSONObject("nextAiringEpisode") : null;
                if (next != null && next.optInt("episode") > 0) {
                    aired.put(entry.optInt("id"), next.optInt("episode") - 1);
                }
            }
            return new HomeContent(hero, sections, aired);
        }, callback);
    }

    /** The extra genre rows (group 0 = latest, binge-worthy and the big genres, 1 = the rest). */
    @NonNull
    public static Cancelable loadHomeMore(int group, @NonNull Callback<List<HomeSection>> callback) {
        final boolean a = group == 0;
        return post(a ? HOME_MORE_A : HOME_MORE_B, new JSONObject(), data -> {
            List<HomeSection> out = new ArrayList<>();
            if (a) {
                addSection(out, "Start Something New", mediaList(data, "fresh"));
                addSection(out, "Binge-worthy Anime", mediaList(data, "binge"));
                addSection(out, "Action-Packed Battles", mediaList(data, "action"));
                addSection(out, "Laugh Out Loud", mediaList(data, "comedy"));
                addSection(out, "Epic Adventures", mediaList(data, "adventure"));
                addSection(out, "Heartfelt Drama", mediaList(data, "drama"));
                addSection(out, "Mind-Bending Mysteries", mediaList(data, "mystery"));
            } else {
                addSection(out, "Cozy Slice of Life", mediaList(data, "slice"));
                addSection(out, "Supernatural Thrills", mediaList(data, "supernatural"));
                addSection(out, "Mecha Madness", mediaList(data, "mecha"));
                addSection(out, "Music & Idols", mediaList(data, "music"));
                addSection(out, "Isekai Escapes", mediaList(data, "isekai"));
                addSection(out, "Psychological Twists", mediaList(data, "psych"));
                addSection(out, "Spine-Chilling Horror", mediaList(data, "horror"));
            }
            return out;
        }, callback);
    }

    /**
     * Searches anime. An empty query lists everything, so the screen is never blank.
     *
     * @param query text to search for (may be empty)
     * @param genre optional AniList genre name, e.g. "Sci-Fi"
     * @param sort  result order
     * @param page  1-based page number
     */
    @NonNull
    public static Cancelable search(
            @NonNull String query,
            @Nullable String genre,
            @NonNull SortOrder sort,
            int page,
            @NonNull Callback<SearchResult> callback) {
        return search(query, genre, sort, page, null, null, callback);
    }

    /**
     * Same as above, with optional AniList formats (e.g. "TV", "MOVIE") and statuses (e.g. "RELEASING").
     * A [statuses] list replaces the status filter the sort order would have set.
     */
    @NonNull
    public static Cancelable search(
            @NonNull String query,
            @Nullable String genre,
            @NonNull SortOrder sort,
            int page,
            @Nullable List<String> formats,
            @Nullable List<String> statuses,
            @NonNull Callback<SearchResult> callback) {
        return search(query, genre, sort, page, formats, statuses, null, 0, callback);
    }

    /** Same again, limited to one anime season ([season] WINTER / SPRING / SUMMER / FALL, [seasonYear] its year). */
    @NonNull
    public static Cancelable search(
            @NonNull String query,
            @Nullable String genre,
            @NonNull SortOrder sort,
            int page,
            @Nullable List<String> formats,
            @Nullable List<String> statuses,
            @Nullable String season,
            int seasonYear,
            @NonNull Callback<SearchResult> callback) {
        return search(query, genre, sort, page, formats, statuses, season, seasonYear, SEARCH_PAGE_SIZE, callback);
    }

    @NonNull
    public static Cancelable search(
            @NonNull String query,
            @Nullable String genre,
            @NonNull SortOrder sort,
            int page,
            @Nullable List<String> formats,
            @Nullable List<String> statuses,
            @Nullable String season,
            int seasonYear,
            int perPage,
            @NonNull Callback<SearchResult> callback) {
        String text = query.trim();
        JSONObject variables = new JSONObject();
        try {
            if (!text.isEmpty()) {
                variables.put("search", text);
            }
            if (genre != null && !genre.isEmpty()) {
                variables.put("genre", genre);
            }
            variables.put("page", page);
            variables.put("perPage", perPage > 0 ? perPage : SEARCH_PAGE_SIZE);
            if (sort == SortOrder.RECENT) {
                variables.put("sort", new JSONArray().put("START_DATE_DESC"));
                // Skip announced-but-unreleased titles so the newest entries are real releases.
                variables.put("statusIn", new JSONArray().put("RELEASING").put("FINISHED"));
            } else if (sort == SortOrder.SCORE) {
                variables.put("sort", new JSONArray().put("SCORE_DESC"));
            } else if (sort == SortOrder.OLDEST) {
                variables.put("sort", new JSONArray().put("START_DATE"));
            } else if (sort == SortOrder.ALPHABETICAL) {
                variables.put("sort", new JSONArray().put("TITLE_ROMAJI"));
            } else {
                variables.put("sort", new JSONArray()
                        .put(text.isEmpty() ? "POPULARITY_DESC" : "SEARCH_MATCH"));
            }
            if (formats != null && !formats.isEmpty()) {
                variables.put("formatIn", new JSONArray(formats));
            }
            if (statuses != null && !statuses.isEmpty()) {
                variables.put("statusIn", new JSONArray(statuses));
            }
            if (season != null && !season.isEmpty() && seasonYear > 0) {
                variables.put("season", season);
                variables.put("seasonYear", seasonYear);
            }
        } catch (JSONException e) {
            callback.onError(e);
            return () -> { };
        }

        return post(SEARCH_QUERY, variables, data -> {
            JSONObject pageObject = data.optJSONObject("Page");
            if (pageObject == null) {
                return new SearchResult(new ArrayList<>(), false, 0);
            }
            List<Anime> items = parseMedia(pageObject.optJSONArray("media"));
            JSONObject pageInfo = pageObject.optJSONObject("pageInfo");
            boolean hasNext = pageInfo != null && pageInfo.optBoolean("hasNextPage", false);
            int total = pageInfo != null ? pageInfo.optInt("total", 0) : 0;
            return new SearchResult(items, hasNext, total);
        }, callback);
    }

    private static List<String> tagNames(JSONObject media) {
        List<String> names = new ArrayList<>();
        JSONArray tags = media.optJSONArray("tags");
        if (tags != null) {
            for (int i = 0; i < tags.length(); i++) {
                JSONObject tag = tags.optJSONObject(i);
                if (tag != null) names.add(tag.optString("name"));
            }
        }
        return names;
    }

    @NonNull
    public static Cancelable genrePage(
            int page, List<String> genres, List<String> tags, SortOrder sort,
            List<String> formats, List<Integer> ids, @NonNull Callback<SearchResult> callback) {
        JSONObject variables = new JSONObject();
        try {
            variables.put("page", page);
            variables.put("sort", new JSONArray().put(sort == SortOrder.ALPHABETICAL
                    ? "TITLE_ROMAJI" : "POPULARITY_DESC"));
            if (!genres.isEmpty()) variables.put("genres", new JSONArray(genres));
            if (!tags.isEmpty()) variables.put("tags", new JSONArray(tags));
            if (!formats.isEmpty()) variables.put("formats", new JSONArray(formats));
            if (!ids.isEmpty()) variables.put("ids", new JSONArray(ids));
        } catch (JSONException e) {
            callback.onError(e);
            return () -> { };
        }
        return post(GENRE_QUERY, variables, data -> {
            JSONObject result = data.getJSONObject("Page");
            JSONArray media = result.getJSONArray("media");
            List<Anime> items = new ArrayList<>();
            for (int i = 0; i < media.length(); i++) {
                JSONObject entry = media.optJSONObject(i);
                if (entry == null || !tagNames(entry).containsAll(tags)) continue;
                Anime anime = parseAnime(entry);
                if (anime.getGenres().containsAll(genres)) items.add(anime);
            }
            return new SearchResult(items, result.getJSONObject("pageInfo").optBoolean("hasNextPage"), 0);
        }, callback);
    }

    @NonNull
    public static Cancelable newEpisodes(
            int page, long fromEpochSec, long toEpochSec, @NonNull Callback<NewEpisodesPage> callback) {
        return newEpisodes(page, 50, fromEpochSec, toEpochSec, callback);
    }

    @NonNull
    public static Cancelable newEpisodes(
            int page, int perPage, long fromEpochSec, long toEpochSec,
            @NonNull Callback<NewEpisodesPage> callback) {
        JSONObject variables = new JSONObject();
        try {
            variables.put("page", page);
            variables.put("perPage", perPage);
            variables.put("from", fromEpochSec);
            variables.put("to", toEpochSec);
        } catch (JSONException e) {
            callback.onError(e);
            return () -> { };
        }

        return post(NEW_EPISODES_QUERY, variables, data -> {
            JSONObject result = data.getJSONObject("Page");
            JSONArray schedules = result.getJSONArray("airingSchedules");
            List<NewEpisode> items = new ArrayList<>();
            for (int i = 0; i < schedules.length(); i++) {
                JSONObject schedule = schedules.optJSONObject(i);
                if (schedule == null) continue;
                JSONObject media = schedule.optJSONObject("media");
                long airedAt = schedule.optLong("airingAt");
                if (media == null || media.optInt("id") <= 0 || media.optBoolean("isAdult")
                        || airedAt <= fromEpochSec || airedAt >= toEpochSec) continue;
                items.add(new NewEpisode(parseAnime(media), airedAt, schedule.optInt("episode"), tagNames(media)));
            }
            JSONObject info = result.optJSONObject("pageInfo");
            return new NewEpisodesPage(items, info != null && info.optBoolean("hasNextPage"));
        }, callback);
    }

    /**
     * Loads everything for the details page. If AniList has no YouTube trailer, MyAnimeList is
     * asked for one before the result is returned.
     */
    @NonNull
    public static Cancelable loadDetail(int id, @NonNull Callback<AnimeDetail> callback) {
        JSONObject variables = new JSONObject();
        try {
            variables.put("id", id);
        } catch (JSONException e) {
            callback.onError(e);
            return () -> { };
        }

        return post(DETAIL_QUERY, variables, AniListApi::parseDetail, callback);
    }

    /** Titles AniList users recommend for this one ("More Like This"). */
    @NonNull
    public static Cancelable loadSimilar(int id, @NonNull Callback<List<Anime>> callback) {
        JSONObject variables = new JSONObject();
        try {
            variables.put("id", id);
        } catch (JSONException e) {
            callback.onError(e);
            return () -> { };
        }
        String query = "query($id:Int){ Media(id:$id,type:ANIME){ recommendations(perPage:18,sort:RATING_DESC)"
                + "{ nodes{ mediaRecommendation{ ...M } } } } } "
                + MEDIA_FIELDS;
        return post(query, variables, data -> {
            JSONObject media = data.optJSONObject("Media");
            JSONObject recs = media != null ? media.optJSONObject("recommendations") : null;
            JSONArray nodes = recs != null ? recs.optJSONArray("nodes") : null;
            JSONArray out = new JSONArray();
            for (int i = 0; nodes != null && i < nodes.length(); i++) {
                JSONObject node = nodes.optJSONObject(i);
                JSONObject m = node != null ? node.optJSONObject("mediaRecommendation") : null;
                if (m != null) {
                    out.put(m);
                }
            }
            return parseMedia(out);
        }, callback);
    }

    // ---------------------------------------------------------------------------------------
    // HTTP
    // ---------------------------------------------------------------------------------------

    /** Which part of the app is asking, for the gate's counters and priority. */
    private static String sourceOf(String query) {
        if (query.equals(DETAIL_QUERY) || query.contains("recommendations(perPage:18")) return "detail";
        if (query.startsWith("query Search")) return "search";
        if (query.startsWith("query Home")) return "home";
        return "other";
    }

    /** Taps wait in line for AniList; rows that load below the fold give way to them. */
    private static AniListGate.Priority priorityOf(String query) {
        return query.startsWith("query HomeMore") ? AniListGate.Priority.BACKGROUND : AniListGate.Priority.USER;
    }

    @NonNull
    private static <T> Cancelable post(
            @NonNull String query,
            @NonNull JSONObject variables,
            @NonNull Parser<T> parser,
            @NonNull Callback<T> callback) {
        final String payload;
        try {
            JSONObject body = new JSONObject();
            body.put("query", query);
            body.put("variables", variables);
            payload = body.toString();
        } catch (JSONException e) {
            callback.onError(e);
            return () -> { };
        }

        final String key = ApiDiskCache.key(payload);
        final long ttl = query.equals(DETAIL_QUERY) ? DETAIL_TTL_MS
                : query.startsWith("query Search") ? SEARCH_TTL_MS : LIST_TTL_MS;
        final String source = sourceOf(query);
        final AniListGate.Priority priority = priorityOf(query);
        final java.util.concurrent.atomic.AtomicBoolean cancelled = new java.util.concurrent.atomic.AtomicBoolean(false);

        IO.execute(() -> {
            if (cancelled.get()) return;
            String fresh = ApiDiskCache.get(key, ttl);
            if (fresh != null) {
                try {
                    T result = parse(200, fresh, parser);
                    AniListGate.noteCacheHit();
                    if (!cancelled.get()) callback.onSuccess(result);
                    return;
                } catch (Exception ignored) {
                    // Ignore unreadable cache entries.
                }
            }
            // AniList asked us to wait: show what we saved instead of queueing behind the pause.
            if (AniListGate.pausedForMs() > 0 && deliverStale(key, parser, callback, cancelled, true)) {
                return;
            }
            final AniListGate.Reply reply;
            try {
                reply = AniListGate.post(payload, source, priority, cancelled::get);
            } catch (IOException e) {
                if (cancelled.get()) return;
                // Busy, offline or AniList down: the last answer we saved beats an error.
                if (deliverStale(key, parser, callback, cancelled, e instanceof AniListGate.RateLimitedException)) {
                    return;
                }
                callback.onError(e);
                return;
            }
            final T result;
            try {
                result = parse(reply.code, reply.body, parser);
                if (reply.code >= 200 && reply.code < 300) {
                    ApiDiskCache.put(key, reply.body);
                }
            } catch (Exception e) {
                if (!cancelled.get()) callback.onError(e);
                return;
            }
            if (!cancelled.get()) {
                callback.onSuccess(result);
            }
        });
        return () -> cancelled.set(true);
    }

    /** Answers from the saved copy (up to 7 days old). Returns false when there is none. */
    private static <T> boolean deliverStale(
            String key, Parser<T> parser, Callback<T> callback,
            java.util.concurrent.atomic.AtomicBoolean cancelled, boolean busy) {
        String stale = ApiDiskCache.get(key, STALE_TTL_MS);
        if (stale == null) {
            return false;
        }
        try {
            T result = parse(200, stale, parser);
            if (busy) {
                AniListGate.noteStaleUsed();
            }
            if (!cancelled.get()) callback.onSuccess(result);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static <T> T parse(int code, String text, Parser<T> parser) throws IOException {
        if (code == 429) {
            throw new IOException("AniList is rate limiting requests. Wait a moment and retry.");
        }

        JSONObject root = null;
        try {
            root = new JSONObject(text);
        } catch (JSONException ignored) {
            // handled below
        }

        if (code < 200 || code >= 300) {
            String message = root != null ? firstError(root) : null;
            throw new IOException(message != null
                    ? message
                    : "AniList error (HTTP " + code + ")");
        }
        if (root == null) {
            throw new IOException("Unexpected response from AniList");
        }

        JSONObject data = root.optJSONObject("data");
        if (data == null) {
            String message = firstError(root);
            throw new IOException(message != null ? message : "Empty response from AniList");
        }
        try {
            return parser.parse(data);
        } catch (JSONException e) {
            throw new IOException("Unexpected data from AniList", e);
        }
    }

    @Nullable
    private static String firstError(JSONObject root) {
        JSONArray errors = root.optJSONArray("errors");
        if (errors == null || errors.length() == 0) {
            return null;
        }
        return str(errors.optJSONObject(0), "message");
    }

    // ---------------------------------------------------------------------------------------
    // JSON parsing
    // ---------------------------------------------------------------------------------------

    private static void addSection(List<HomeSection> out, String title, List<Anime> items) {
        if (!items.isEmpty()) {
            out.add(new HomeSection(title, items));
        }
    }

    private static List<Anime> mediaList(JSONObject data, String key) {
        JSONObject page = data.optJSONObject(key);
        if (page == null) {
            return new ArrayList<>();
        }
        return parseMedia(page.optJSONArray("media"));
    }

    private static List<Anime> parseMedia(@Nullable JSONArray array) {
        List<Anime> list = new ArrayList<>();
        if (array == null) {
            return list;
        }
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.optJSONObject(i);
            if (item != null && !item.isNull("id")) {
                list.add(parseAnime(item));
            }
        }
        return list;
    }


    private static AnimeDetail parseDetail(JSONObject data) throws JSONException, IOException {
        JSONObject m = data.optJSONObject("Media");
        if (m == null) {
            throw new IOException("This anime could not be found.");
        }
        AnimeDetail.Builder b = new AnimeDetail.Builder();
        b.anime = parseAnime(m);
        b.malId = intOrZero(m, "idMal");
        b.durationMinutes = intOrZero(m, "duration");
        b.startDate = dateLabel(m.optJSONObject("startDate"));

        JSONObject trailer = m.optJSONObject("trailer");
        if (trailer != null && "youtube".equalsIgnoreCase(str(trailer, "site"))) {
            b.trailerYoutubeId = str(trailer, "id");
        }

        JSONObject studios = m.optJSONObject("studios");
        if (studios != null) {
            JSONArray nodes = studios.optJSONArray("nodes");
            for (int i = 0; nodes != null && i < nodes.length(); i++) {
                String name = str(nodes.optJSONObject(i), "name");
                if (name != null) {
                    b.studios.add(name);
                }
            }
        }

        JSONObject stats = m.optJSONObject("stats");
        JSONArray distribution = stats != null ? stats.optJSONArray("scoreDistribution") : null;
        for (int i = 0; distribution != null && i < distribution.length(); i++) {
            JSONObject row = distribution.optJSONObject(i);
            if (row != null) {
                b.ratingCount += row.optInt("amount", 0);
            }
        }

        JSONObject next = m.optJSONObject("nextAiringEpisode");
        b.nextEpisode = next != null ? intOrZero(next, "episode") : 0;

        // Streaming sites often list several copies of each episode; keep the first of each.
        JSONArray streaming = m.optJSONArray("streamingEpisodes");
        List<Integer> seen = new ArrayList<>();
        for (int i = 0; streaming != null && i < streaming.length(); i++) {
            JSONObject row = streaming.optJSONObject(i);
            String title = str(row, "title");
            if (title == null) {
                continue;
            }
            int number = i + 1;
            String name = title;
            Matcher matcher = EPISODE_TITLE.matcher(title.trim());
            if (matcher.matches()) {
                number = Integer.parseInt(matcher.group(1));
                name = matcher.group(2).trim();
            }
            if (seen.contains(number)) {
                continue;
            }
            seen.add(number);
            b.streamingEpisodes.add(new EpisodeInfo(
                    number, name.isEmpty() ? null : name, str(row, "thumbnail"), 0, null));
        }

        JSONObject schedule = m.optJSONObject("airingSchedule");
        JSONArray scheduleNodes = schedule != null ? schedule.optJSONArray("nodes") : null;
        Map<Integer, Long> airTimes = new HashMap<>();
        for (int i = 0; scheduleNodes != null && i < scheduleNodes.length(); i++) {
            JSONObject node = scheduleNodes.optJSONObject(i);
            if (node != null && node.optInt("episode", 0) > 0) {
                airTimes.put(node.optInt("episode"), node.optLong("airingAt", 0L));
            }
        }
        if (next != null && next.optLong("airingAt", 0L) > 0) {
            airTimes.put(intOrZero(next, "episode"), next.optLong("airingAt", 0L));
        }
        b.airTimes = airTimes;

        JSONObject relations = m.optJSONObject("relations");
        JSONArray edges = relations != null ? relations.optJSONArray("edges") : null;
        for (int i = 0; edges != null && i < edges.length(); i++) {
            JSONObject edge = edges.optJSONObject(i);
            JSONObject node = edge != null ? edge.optJSONObject("node") : null;
            String type = str(edge, "relationType");
            if (node == null || type == null || !"ANIME".equals(str(node, "type"))) {
                continue;
            }
            if (!"PREQUEL".equals(type) && !"SEQUEL".equals(type)) {
                continue;
            }
            JSONObject title = node.optJSONObject("title");
            String name = str(title, "english");
            if (name == null) {
                name = str(title, "romaji");
            }
            if (name != null && !node.isNull("id")) {
                b.related.add(new RelatedAnime(node.optInt("id"), name, type));
            }
        }

        JSONObject recs = m.optJSONObject("recommendations");
        JSONArray recNodes = recs != null ? recs.optJSONArray("nodes") : null;
        JSONArray recMedia = new JSONArray();
        for (int i = 0; recNodes != null && i < recNodes.length(); i++) {
            JSONObject node = recNodes.optJSONObject(i);
            JSONObject rm = node != null ? node.optJSONObject("mediaRecommendation") : null;
            if (rm != null) {
                recMedia.put(rm);
            }
        }
        b.similar = parseMedia(recMedia);

        JSONObject characters = m.optJSONObject("characters");
        JSONArray characterEdges = characters != null ? characters.optJSONArray("edges") : null;
        for (int i = 0; characterEdges != null && i < characterEdges.length(); i++) {
            JSONObject edge = characterEdges.optJSONObject(i);
            if (edge == null) {
                continue;
            }
            JSONObject node = edge.optJSONObject("node");
            String character = node != null ? str(node.optJSONObject("name"), "full") : null;
            JSONArray actors = edge.optJSONArray("voiceActors");
            String actor = (actors != null && actors.length() > 0)
                    ? str(actors.optJSONObject(0).optJSONObject("name"), "full")
                    : null;
            if (actor != null && character != null) {
                b.cast.add(actor + " as " + character);
            }
        }

        JSONObject staff = m.optJSONObject("staff");
        JSONArray staffEdges = staff != null ? staff.optJSONArray("edges") : null;
        for (int i = 0; staffEdges != null && i < staffEdges.length(); i++) {
            JSONObject edge = staffEdges.optJSONObject(i);
            if (edge == null) {
                continue;
            }
            JSONObject node = edge.optJSONObject("node");
            String role = str(edge, "role");
            String name = node != null ? str(node.optJSONObject("name"), "full") : null;
            if (role != null && name != null) {
                b.credits.add(new CreditEntry(role, name));
            }
        }
        return b.build();
    }

    /** "2012.07.08", or just "2012" / "2012.07" when AniList only knows part of the date. */
    private static String dateLabel(@Nullable JSONObject d) {
        if (d == null) {
            return "";
        }
        int year = intOrZero(d, "year");
        int month = intOrZero(d, "month");
        int day = intOrZero(d, "day");
        if (year == 0) {
            return "";
        }
        if (month == 0) {
            return String.valueOf(year);
        }
        if (day == 0) {
            return String.format(java.util.Locale.US, "%d.%02d", year, month);
        }
        return String.format(java.util.Locale.US, "%d.%02d.%02d", year, month, day);
    }

    /** Strong, non-spoiler AniList tags by anime id (filled for the trending row). */
    private static final java.util.Map<Integer, List<String>> TOP_TAGS = new java.util.concurrent.ConcurrentHashMap<>();

    /** The same, with the rank cut-off lowered to 40 (used to fill the details page when a title has few genres). */
    private static final java.util.Map<Integer, List<String>> LOOSE_TAGS = new java.util.concurrent.ConcurrentHashMap<>();

    /** The anime's top tags, best first; empty when none were loaded. */
    @NonNull
    public static List<String> tagsFor(int animeId) {
        List<String> t = TOP_TAGS.get(animeId);
        return t == null ? java.util.Collections.<String>emptyList() : t;
    }

    /** Tags with rank at least [minRank] (60 or 40 are kept; anything below 60 uses the 40 list). */
    @NonNull
    public static List<String> tagsFor(int animeId, int minRank) {
        if (minRank >= 60) return tagsFor(animeId);
        List<String> t = LOOSE_TAGS.get(animeId);
        return t == null ? java.util.Collections.<String>emptyList() : t;
    }

    private static Anime parseAnime(JSONObject o) {
        JSONObject title = o.optJSONObject("title");
        JSONObject cover = o.optJSONObject("coverImage");

        List<String> genres = new ArrayList<>();
        JSONArray genreArray = o.optJSONArray("genres");
        if (genreArray != null) {
            for (int i = 0; i < genreArray.length(); i++) {
                String genre = genreArray.optString(i, "");
                if (!genre.isEmpty()) {
                    genres.add(genre);
                }
            }
        }

        // Only non-spoiler tags are displayed on the hero.
        JSONArray tagArray = o.optJSONArray("tags");
        if (tagArray != null) {
            List<String> tags = new ArrayList<>();
            List<String> loose = new ArrayList<>();
            for (int i = 0; i < tagArray.length(); i++) {
                JSONObject t = tagArray.optJSONObject(i);
                if (t != null && !t.optBoolean("isMediaSpoiler", false)) {
                    int rank = t.optInt("rank", 0);
                    String n = t.optString("name", "");
                    if (!n.isEmpty()) {
                        if (rank >= 60) tags.add(n);
                        if (rank >= 40) loose.add(n);
                    }
                }
            }
            TOP_TAGS.put(o.optInt("id"), tags);
            LOOSE_TAGS.put(o.optInt("id"), loose);
        }

        Anime anime = new Anime(
                o.optInt("id"),
                str(title, "romaji"),
                str(title, "english"),
                str(title, "native"),
                str(cover, "large"),
                str(cover, "extraLarge"),
                str(cover, "color"),
                str(o, "bannerImage"),
                str(o, "description"),
                intOrZero(o, "averageScore"),
                intOrZero(o, "episodes"),
                str(o, "format"),
                intOrZero(o, "seasonYear"),
                genres,
                str(o, "status"));
        AnimeCache.rememberMalId(anime.getId(), intOrZero(o, "idMal"));
        AnimeCache.put(anime);
        Catalog.noteAnime(anime);
        return anime;
    }

    /** Null-safe string read that treats JSON null as null (org.json would give "null"). */
    @Nullable
    private static String str(@Nullable JSONObject o, String key) {
        if (o == null || o.isNull(key)) {
            return null;
        }
        String value = o.optString(key, "");
        return value.isEmpty() ? null : value;
    }

    private static int intOrZero(JSONObject o, String key) {
        return o.isNull(key) ? 0 : o.optInt(key, 0);
    }
}
