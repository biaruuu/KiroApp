package com.biaruuu.kiro.data;

import androidx.annotation.NonNull;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Everything the Home screen needs: hero carousel items plus the poster rows. */
public final class HomeContent {

    private final List<Anime> hero;
    private final List<HomeSection> sections;

    private final Map<Integer, Integer> aired;

    public HomeContent(@NonNull List<Anime> hero, @NonNull List<HomeSection> sections,
                       @NonNull Map<Integer, Integer> aired) {
        this.aired = Collections.unmodifiableMap(aired);
        this.hero = Collections.unmodifiableList(hero);
        this.sections = Collections.unmodifiableList(sections);
    }

    /** The aired count can be smaller than the announced season length. */
    @NonNull
    public Map<Integer, Integer> getAired() {
        return aired;
    }

    @NonNull
    public List<Anime> getHero() {
        return hero;
    }

    @NonNull
    public List<HomeSection> getSections() {
        return sections;
    }
}
