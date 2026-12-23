package com.biaruuu.kiro.data;

import java.time.LocalDate;
import java.time.Month;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** The numbers behind Kiro Wrapped, worked out from the daily watch record. No Android code here. */
public final class WrappedStats {
    private WrappedStats() {}

    public static final class Day {
        public final long day;
        public final int seconds, episodes;
        public final Map<String, Integer> genres;
        public final Map<Integer, Integer> anime;

        public Day(long day, int seconds, int episodes, Map<String, Integer> genres, Map<Integer, Integer> anime) {
            this.day = day;
            this.seconds = seconds;
            this.episodes = episodes;
            this.genres = genres;
            this.anime = anime;
        }
    }

    public static final class Share {
        public final String name;
        /** Share of all genre time, 0 to 1. */
        public final float share;

        Share(String name, float share) {
            this.name = name;
            this.share = share;
        }
    }

    public static final class Summary {
        public int minutes, episodes, activeDays, bestStreak;
        /** "" when nothing was watched. */
        public String busiestMonth = "";
        public final List<Share> genres = new ArrayList<>();
        /** {anime id, seconds}, most watched first. */
        public final List<int[]> anime = new ArrayList<>();
        /** Seconds that are tied to a known anime. */
        public long animeSeconds, seconds;
        /** Seconds watched per month (January first) and per weekday (Monday first). */
        public final int[] months = new int[12], weekdays = new int[7];
        /** The day with the most watching, as an epoch day, and its seconds. 0 seconds when there is none. */
        public long biggestDay;
        public int biggestSeconds;
    }

    /** The year Wrapped is about on this date (December to 15 January), or 0 outside that window. */
    public static int season(LocalDate today) {
        if (today.getMonth() == Month.DECEMBER) return today.getYear();
        if (today.getMonth() == Month.JANUARY && today.getDayOfMonth() <= 15) return today.getYear() - 1;
        return 0;
    }

    public static Summary of(List<Day> days, int year) {
        Summary out = new Summary();
        TreeMap<Long, Day> mine = new TreeMap<>();
        for (Day d : days) {
            if (LocalDate.ofEpochDay(d.day).getYear() == year) mine.put(d.day, d);
        }
        Map<String, Long> genres = new HashMap<>();
        Map<Integer, Long> anime = new HashMap<>();
        long[] months = new long[13];
        long previous = Long.MIN_VALUE;
        int run = 0;
        for (Day d : mine.values()) {
            out.seconds += d.seconds;
            out.episodes += d.episodes;
            LocalDate date = LocalDate.ofEpochDay(d.day);
            months[date.getMonthValue()] += d.seconds;
            out.months[date.getMonthValue() - 1] += d.seconds;
            out.weekdays[date.getDayOfWeek().getValue() - 1] += d.seconds;
            if (d.seconds > out.biggestSeconds) {
                out.biggestSeconds = d.seconds;
                out.biggestDay = d.day;
            }
            for (Map.Entry<String, Integer> g : d.genres.entrySet()) genres.merge(g.getKey(), (long) g.getValue(), Long::sum);
            for (Map.Entry<Integer, Integer> a : d.anime.entrySet()) {
                anime.merge(a.getKey(), (long) a.getValue(), Long::sum);
                out.animeSeconds += a.getValue();
            }
            // The same rule as the daily streak: a minute watched or an episode finished.
            if (d.seconds >= 60 || d.episodes > 0) {
                out.activeDays++;
                run = d.day == previous + 1 ? run + 1 : 1;
                previous = d.day;
                out.bestStreak = Math.max(out.bestStreak, run);
            }
        }
        out.minutes = (int) (out.seconds / 60);

        int busiest = 0;
        for (int m = 1; m <= 12; m++) if (months[m] > months[busiest]) busiest = m;
        if (busiest > 0) {
            String name = Month.of(busiest).name();
            out.busiestMonth = name.charAt(0) + name.substring(1).toLowerCase(java.util.Locale.ROOT);
        }

        long total = 0;
        for (long v : genres.values()) total += v;
        List<Map.Entry<String, Long>> g = new ArrayList<>(genres.entrySet());
        g.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
        for (int i = 0; i < Math.min(5, g.size()); i++) {
            out.genres.add(new Share(g.get(i).getKey(), total == 0 ? 0f : (float) g.get(i).getValue() / total));
        }

        List<Map.Entry<Integer, Long>> a = new ArrayList<>(anime.entrySet());
        Collections.sort(a, (x, y) -> Long.compare(y.getValue(), x.getValue()));
        for (int i = 0; i < Math.min(5, a.size()); i++) {
            out.anime.add(new int[] {a.get(i).getKey(), (int) Math.min(Integer.MAX_VALUE, a.get(i).getValue())});
        }
        return out;
    }

    /** A friendly title for the summary card. */
    public static String persona(Summary s) {
        if (s.activeDays >= 200) return "Daily Devotee";
        if (s.episodes >= 500) return "Marathon Runner";
        String top = s.genres.isEmpty() ? "" : s.genres.get(0).name;
        switch (top) {
            case "Action": return "Action Hero";
            case "Adventure": return "Born Adventurer";
            case "Comedy": return "Comedy Chaser";
            case "Drama": return "Drama Seeker";
            case "Fantasy": return "Fantasy Wanderer";
            case "Romance": return "Hopeless Romantic";
            case "Slice of Life": return "Cozy Watcher";
            default: return "Anime Explorer";
        }
    }
}
