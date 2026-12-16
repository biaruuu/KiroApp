package com.biaruuu.kiro.data;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * On-device storage for "My List" (the Watchlist and the hearts). Lives in SharedPreferences,
 * so it survives restarts and needs no account.
 */
public final class MyListStore {

    private static final String FILE = "kiro_user_data";
    private static final String KEY_LIST = "my_list";

    /** What the list remembers about an anime. */
    public static final class Entry {
        public final int id;
        public final String title;
        public final String posterUrl;
        /** When it was added to My List / rated (ms). */
        public final long addedAt;
        /** AniList average score 0-100 when it was saved. */
        public final int score;
        /** Marked with the heart. */
        public final boolean fav;
        /** "MOVIE", "SERIES", or empty when not known yet. */
        public final String format;
        /** When AniList last updated the title (ms), 0 when not known yet. */
        public final long updated;

        public Entry(int id, String title, String posterUrl, long addedAt, int score) {
            this(id, title, posterUrl, addedAt, score, false, "", 0L);
        }

        public Entry(int id, String title, String posterUrl, long addedAt, int score,
                     boolean fav, String format, long updated) {
            this.fav = fav;
            this.format = format != null ? format : "";
            this.updated = updated;
            this.id = id;
            this.title = title;
            this.posterUrl = posterUrl;
            this.addedAt = addedAt;
            this.score = score;
        }
    }

    private MyListStore() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    /** Keep the returned unsubscribe action alive as long as the screen observes the list. */
    public static Runnable observe(Context context, Runnable onChange) {
        SharedPreferences store = prefs(context);
        SharedPreferences.OnSharedPreferenceChangeListener listener = (p, key) -> {
            if (key == null || KEY_LIST.equals(key)) onChange.run();
        };
        store.registerOnSharedPreferenceChangeListener(listener);
        return () -> store.unregisterOnSharedPreferenceChangeListener(listener);
    }

    private static JSONObject read(SharedPreferences p, String key) {
        try {
            return new JSONObject(p.getString(key, "{}"));
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    public static boolean isInList(@NonNull Context context, int animeId) {
        return read(prefs(context), KEY_LIST).has(String.valueOf(animeId));
    }

    /** Adds the anime if missing, removes it if present. Returns true when it is now in the list. */
    public static boolean toggle(@NonNull Context context, @NonNull Anime anime) {
        if (!CloudSync.allowed(context)) return false;
        SharedPreferences p = prefs(context);
        JSONObject list = read(p, KEY_LIST);
        String key = String.valueOf(anime.getId());
        boolean nowInList;
        if (list.has(key)) {
            list.remove(key);
            nowInList = false;
        } else {
            try {
                JSONObject entry = new JSONObject();
                entry.put("title", anime.getDisplayTitle());
                entry.put("poster", anime.getPosterUrl() != null ? anime.getPosterUrl() : "");
                entry.put("at", System.currentTimeMillis());
                entry.put("score", anime.getAverageScore());
                String f = anime.getFormat();
                if (f != null && !f.isEmpty()) entry.put("format", "MOVIE".equalsIgnoreCase(f) ? "MOVIE" : "SERIES");
                list.put(key, entry);
            } catch (JSONException ignored) {
                return false;
            }
            nowInList = true;
        }
        p.edit().putString(KEY_LIST, list.toString()).apply();
        CloudSync.libraryChanged(context);
        return nowInList;
    }

    /** Saves (or removes) a title from raw fields, for screens that have no Anime object. */
    public static void setSaved(@NonNull Context context, int id, String title, String poster, int score, boolean saved) {
        if (!CloudSync.allowed(context)) return;
        if (!saved) {
            remove(context, id);
            return;
        }
        if (isInList(context, id)) return;
        SharedPreferences p = prefs(context);
        JSONObject list = read(p, KEY_LIST);
        try {
            JSONObject entry = new JSONObject();
            entry.put("title", title != null ? title : "");
            entry.put("poster", poster != null ? poster : "");
            entry.put("at", System.currentTimeMillis());
            entry.put("score", score);
            list.put(String.valueOf(id), entry);
        } catch (JSONException ignored) {
            return;
        }
        p.edit().putString(KEY_LIST, list.toString()).apply();
        CloudSync.libraryChanged(context);
    }

    /** Marks or unmarks a Watchlist title with the heart. */
    public static void setFavorite(@NonNull Context context, int id, boolean fav) {
        SharedPreferences p = prefs(context);
        JSONObject list = read(p, KEY_LIST);
        JSONObject e = list.optJSONObject(String.valueOf(id));
        if (e == null) return;
        try {
            e.put("fav", fav);
        } catch (JSONException ignored) {
            return;
        }
        p.edit().putString(KEY_LIST, list.toString()).apply();
        CloudSync.libraryChanged(context);
    }

    public static boolean isFavorite(@NonNull Context context, int id) {
        JSONObject e = read(prefs(context), KEY_LIST).optJSONObject(String.valueOf(id));
        return e != null && e.optBoolean("fav", false);
    }

    /** Fills in the format and last-updated time of Watchlist titles (ids, formats and times line up). */
    public static void applyMeta(@NonNull Context context, @NonNull int[] ids, @NonNull String[] formats, @NonNull long[] updated) {
        SharedPreferences p = prefs(context);
        JSONObject list = read(p, KEY_LIST);
        boolean changed = false;
        for (int i = 0; i < ids.length; i++) {
            JSONObject e = list.optJSONObject(String.valueOf(ids[i]));
            if (e == null) continue;
            try {
                e.put("format", formats[i]);
                e.put("updated", updated[i]);
                changed = true;
            } catch (JSONException ignored) {
                // keep going
            }
        }
        if (changed) {
            p.edit().putString(KEY_LIST, list.toString()).apply();
            CloudSync.libraryChanged(context);
        }
    }

    /** One-time: removes the old per-show status data (Watching, Plan to watch, ...) from this phone. */
    public static void dropLegacyStatus(@NonNull Context context) {
        SharedPreferences p = prefs(context);
        if (p.getBoolean("status_cleared_1_0_57", false)) return;
        p.edit().remove("status").putBoolean("status_cleared_1_0_57", true).apply();
    }

    /** Everything in My List, in no particular order (the Library tab sorts it). */
    @NonNull
    public static List<Entry> all(@NonNull Context context) {
        JSONObject list = read(prefs(context), KEY_LIST);
        List<Entry> out = new ArrayList<>();
        Iterator<String> keys = list.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            JSONObject e = list.optJSONObject(key);
            if (e != null) {
                try {
                    int id = Integer.parseInt(key);
                    out.add(new Entry(id, e.optString("title"), e.optString("poster"),
                            e.optLong("at"), e.optInt("score"),
                            e.optBoolean("fav", false), e.optString("format", ""), e.optLong("updated", 0L)));
                } catch (NumberFormatException ignored) {
                    // skip a corrupt key
                }
            }
        }
        return out;
    }

    /** Takes an anime out of My List. */
    public static void remove(@NonNull Context context, int animeId) {
        SharedPreferences p = prefs(context);
        JSONObject list = read(p, KEY_LIST);
        list.remove(String.valueOf(animeId));
        p.edit().putString(KEY_LIST, list.toString()).apply();
        CloudSync.libraryChanged(context);
    }

    /** One-time cleanup: the rating feature is gone, so its saved data is deleted. */
    public static void dropLegacyRatings(@NonNull Context context) {
        SharedPreferences p = prefs(context);
        if (p.getBoolean("ratings_cleared_1_0_58", false)) return;
        p.edit().remove("ratings").remove("rated_meta").putBoolean("ratings_cleared_1_0_58", true).apply();
    }
}
