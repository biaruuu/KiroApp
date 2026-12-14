package com.biaruuu.kiro.data;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * "Continue watching": the latest episode and position per anime, newest first, kept on the
 * device. Positions under 10 seconds are not worth resuming; finished episodes are dropped.
 */
public final class WatchHistory {

    private static final String PREFS = "kiro_user_data";
    private static final String KEY = "watch_history";
    private static final int MAX = 60;
    private static final long MIN_RESUME_MS = 10_000L;

    private WatchHistory() {
    }

    public static final class Entry {
        public final int animeId;
        public final int episode;
        public final long positionMs;
        public final long durationMs;
        @NonNull public final String title;
        @Nullable public final String image;
        @Nullable public final String thumb;
        public final long updatedAt;
        /** The episode's own name ("" for entries saved before 1.0.59). */
        @NonNull public final String epTitle;
        /** The audio language the viewer used ("Filipino", "Japanese", "English"), "" when not saved. */
        @NonNull public final String audio;
        /** 1 = subtitles were on, 0 = off, -1 = not saved (entries from before 1.0.61). */
        public final int subs;

        public Entry(int animeId, int episode, long positionMs, long durationMs,
                     @NonNull String title, @Nullable String image, @Nullable String thumb, long updatedAt) {
            this(animeId, episode, positionMs, durationMs, title, image, thumb, updatedAt, "");
        }

        public Entry(int animeId, int episode, long positionMs, long durationMs,
                     @NonNull String title, @Nullable String image, @Nullable String thumb, long updatedAt,
                     @Nullable String epTitle) {
            this(animeId, episode, positionMs, durationMs, title, image, thumb, updatedAt, epTitle, "", -1);
        }

        public Entry(int animeId, int episode, long positionMs, long durationMs,
                     @NonNull String title, @Nullable String image, @Nullable String thumb, long updatedAt,
                     @Nullable String epTitle, @Nullable String audio, int subs) {
            this.epTitle = epTitle == null ? "" : epTitle;
            this.audio = audio == null ? "" : audio;
            this.subs = subs;
            this.animeId = animeId;
            this.episode = episode;
            this.positionMs = positionMs;
            this.durationMs = durationMs;
            this.title = title;
            this.image = image;
            this.thumb = thumb;
            this.updatedAt = updatedAt;
        }

        /** 0..1 of the episode that has been watched. */
        public float progress() {
            return durationMs > 0 ? Math.min(1f, (float) positionMs / durationMs) : 0f;
        }
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Newest first. */
    @NonNull
    public static synchronized List<Entry> all(@NonNull Context context) {
        List<Entry> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs(context).getString(KEY, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                out.add(new Entry(
                        o.getInt("a"), o.getInt("e"), o.optLong("p"), o.optLong("d"),
                        o.optString("t", ""),
                        o.isNull("i") ? null : o.optString("i", null),
                        o.isNull("h") ? null : o.optString("h", null),
                        o.optLong("u"), o.optString("n", ""), o.optString("al", ""), o.optInt("sb", -1)));
            }
        } catch (Exception ignored) {
            // Corrupt data: start over.
        }
        Collections.sort(out, (x, y) -> Long.compare(y.updatedAt, x.updatedAt));
        return out;
    }

    /** Saves progress for an anime (replacing its older entry). */
    public static synchronized void save(@NonNull Context context, @NonNull Entry e) {
        if (!CloudSync.allowed(context)) return;
        List<Entry> list = all(context);
        // Keep an already-known episode name when the player had none this time.
        if (e.epTitle.isEmpty()) {
            for (Entry old : list) {
                if (old.animeId == e.animeId && old.episode == e.episode && !old.epTitle.isEmpty()) {
                    e = new Entry(e.animeId, e.episode, e.positionMs, e.durationMs, e.title, e.image, e.thumb,
                            e.updatedAt, old.epTitle, e.audio, e.subs);
                    break;
                }
            }
        }
        List<Entry> next = new ArrayList<>();
        next.add(e);
        for (Entry old : list) {
            if (!(old.animeId == e.animeId && old.episode == e.episode) && next.size() < MAX) {
                next.add(old);
            }
        }
        write(context, next);
    }

    public static synchronized void remove(@NonNull Context context, int animeId) {
        List<Entry> next = new ArrayList<>();
        for (Entry old : all(context)) {
            if (old.animeId != animeId) {
                next.add(old);
            }
        }
        write(context, next);
    }

    /** Removes one episode's entry. */
    public static synchronized void removeEntry(@NonNull Context context, int animeId, int episode) {
        List<Entry> next = new ArrayList<>();
        for (Entry old : all(context)) {
            if (!(old.animeId == animeId && old.episode == episode)) next.add(old);
        }
        write(context, next);
    }

    /** Removes several entries at once (for the Select mode). */
    public static synchronized void removeMany(@NonNull Context context, @NonNull List<Entry> gone) {
        List<Entry> next = new ArrayList<>();
        for (Entry old : all(context)) {
            boolean drop = false;
            for (Entry g : gone) {
                if (g.animeId == old.animeId && g.episode == old.episode) { drop = true; break; }
            }
            if (!drop) next.add(old);
        }
        write(context, next);
    }

    /** Puts entries back (UNDO), keeping the newest first and the size limit. */
    public static synchronized void restoreMany(@NonNull Context context, @NonNull List<Entry> back) {
        List<Entry> next = new ArrayList<>(all(context));
        for (Entry b : back) {
            boolean have = false;
            for (Entry n : next) if (n.animeId == b.animeId && n.episode == b.episode) { have = true; break; }
            if (!have) next.add(b);
        }
        Collections.sort(next, (x, y) -> Long.compare(y.updatedAt, x.updatedAt));
        write(context, next.size() > MAX ? new ArrayList<>(next.subList(0, MAX)) : next);
    }

    /** Fills in an episode's name without touching its time or order, and without a cloud sync. */
    public static synchronized void setEpTitle(@NonNull Context context, int animeId, int episode, @NonNull String title) {
        List<Entry> next = new ArrayList<>();
        boolean changed = false;
        for (Entry old : all(context)) {
            if (old.animeId == animeId && old.episode == episode && !title.equals(old.epTitle)) {
                next.add(new Entry(old.animeId, old.episode, old.positionMs, old.durationMs, old.title,
                        old.image, old.thumb, old.updatedAt, title, old.audio, old.subs));
                changed = true;
            } else {
                next.add(old);
            }
        }
        if (changed) write(context, next, false);
    }

    /** Clears the whole History, which also resets the saved resume positions. */
    public static synchronized void clear(@NonNull Context context) {
        write(context, new ArrayList<>());
    }

    /** Where to resume this episode (0 = from the start). */
    public static long positionFor(@NonNull Context context, int animeId, int episode) {
        for (Entry e : all(context)) {
            if (e.animeId == animeId && e.episode == episode) {
                boolean nearEnd = e.durationMs > 0 && e.positionMs >= e.durationMs * 0.93;
                return (e.positionMs < MIN_RESUME_MS || nearEnd) ? 0L : e.positionMs;
            }
        }
        return 0L;
    }

    private static void write(Context context, List<Entry> list) {
        write(context, list, true);
    }

    private static void write(Context context, List<Entry> list, boolean notifyCloud) {
        try {
            JSONArray arr = new JSONArray();
            for (Entry e : list) {
                arr.put(new JSONObject()
                        .put("a", e.animeId).put("e", e.episode)
                        .put("p", e.positionMs).put("d", e.durationMs)
                        .put("t", e.title)
                        .put("i", e.image == null ? JSONObject.NULL : e.image)
                        .put("h", e.thumb == null ? JSONObject.NULL : e.thumb)
                        .put("u", e.updatedAt).put("n", e.epTitle).put("al", e.audio).put("sb", e.subs));
            }
            prefs(context).edit().putString(KEY, arr.toString()).apply();
            if (notifyCloud) CloudSync.libraryChanged(context);
        } catch (Exception ignored) {
            // Best effort.
        }
    }
}
