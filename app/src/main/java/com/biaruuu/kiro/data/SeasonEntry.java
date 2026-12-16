package com.biaruuu.kiro.data;

import androidx.annotation.NonNull;

/** One entry of the season dropdown: a TV season, part, ONA or movie of the same franchise. */
public final class SeasonEntry {

    private final int id;
    private final String title;
    private final int sortKey;
    private final int episodes;
    private final String format;

    public SeasonEntry(int id, @NonNull String title, int sortKey, int episodes, @NonNull String format) {
        this.format = format;
        this.episodes = episodes;
        this.id = id;
        this.title = title;
        this.sortKey = sortKey;
    }

    public int getId() {
        return id;
    }

    @NonNull
    public String getTitle() {
        return title;
    }

    /** yyyymmdd of the first air date; 0 when unknown. */
    public int getSortKey() {
        return sortKey;
    }

    @NonNull
    public String getFormat() {
        return format;
    }

    /** Aired episode count, or 0 when unknown. */
    public int getEpisodes() {
        return episodes;
    }
}
