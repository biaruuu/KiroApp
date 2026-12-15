package com.biaruuu.kiro.data;

import androidx.annotation.NonNull;

import java.util.Collections;
import java.util.List;

/** One page of "new episode" results: a title, when its latest episode aired, and that episode's number. */
public final class NewEpisodeResult {

    private final List<Anime> items;
    private final long[] airedAtSec;
    private final int[] episodes;
    private final boolean hasNext;

    public NewEpisodeResult(@NonNull List<Anime> items, @NonNull long[] airedAtSec, @NonNull int[] episodes, boolean hasNext) {
        this.items = Collections.unmodifiableList(items);
        this.airedAtSec = airedAtSec;
        this.episodes = episodes;
        this.hasNext = hasNext;
    }

    @NonNull
    public List<Anime> getItems() {
        return items;
    }

    /** Unix seconds at which item [index] aired. */
    public long airedAtSec(int index) {
        return airedAtSec[index];
    }

    public int episode(int index) {
        return episodes[index];
    }

    public boolean hasNext() {
        return hasNext;
    }
}
