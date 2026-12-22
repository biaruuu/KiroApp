package com.biaruuu.kiro.ui.player;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * Netflix's timing rules on a parsed subtitle file, in media time, so pause, seek, speed and subtitle delay
 * need no special handling: each caption stays 5/6 to 7 seconds, and one too long for two lines is shown in
 * parts. Signs and pictures the file places itself are left exactly as they are.
 */
public final class CaptionTiming {
    public static final long MIN_US = 833_333L;
    public static final long MAX_US = 7_000_000L;

    private CaptionTiming() {}

    public static final class Event {
        public final int source;
        public final long start;
        public long end;
        public final String text;
        public final boolean placed;

        public Event(int source, long start, long end, String text, boolean placed) {
            this.source = source;
            this.start = start;
            this.end = end;
            this.text = text;
            this.placed = placed;
        }
    }

    /** One thing to show: characters {from, to} of caption [source], from start to end. */
    public static final class Part {
        public final int source, from, to;
        public final long start, end;

        Part(int source, int from, int to, long start, long end) {
            this.source = source;
            this.from = from;
            this.to = to;
            this.start = start;
            this.end = end;
        }
    }

    /** [events] must be in order of start time. */
    public static List<Part> shape(List<Event> events) {
        List<Part> out = new ArrayList<>();
        for (int i = 0; i < events.size(); i++) {
            Event e = events.get(i);
            if (e.placed) {
                out.add(new Part(e.source, 0, e.text.length(), e.start, e.end));
                continue;
            }
            // Where the next dialogue starts; a caption is never stretched into it.
            long next = -1;
            for (int j = i + 1; j < events.size(); j++) {
                Event o = events.get(j);
                if (!o.placed && o.start > e.start) {
                    next = o.start;
                    break;
                }
            }
            String flat = e.text.replace('\n', ' ');
            boolean speakers = e.text.startsWith("-") && e.text.indexOf("\n-") > 0;
            List<int[]> cuts = new ArrayList<>();
            if (speakers) cuts.add(new int[] {0, flat.length()});
            else cuts = NetflixLines.parts(flat);
            int count = cuts.size();

            long end = e.end;
            long wanted = e.start + count * MIN_US;
            // The last caption of a batch has no known neighbour, so it is not stretched.
            if (end < wanted && next > 0) end = Math.max(end, Math.min(wanted, next));
            end = Math.min(end, e.start + count * MAX_US);

            int chars = 0;
            for (int[] c : cuts) chars += c[1] - c[0];
            long total = end - e.start;
            // Every part gets the minimum first; the rest follows its length.
            long base = Math.min(MIN_US, total / count);
            long spare = total - base * count;
            long at = e.start;
            for (int k = 0; k < count; k++) {
                int[] c = cuts.get(k);
                long length = base + spare * (c[1] - c[0]) / Math.max(1, chars);
                long stop = k == count - 1 ? end : at + Math.min(length, MAX_US);
                out.add(new Part(e.source, c[0], c[1], at, Math.min(stop, at + MAX_US)));
                at = stop;
            }
        }
        return out;
    }

    /** Every moment at which what is on screen changes. */
    public static long[] edges(List<Part> parts) {
        TreeSet<Long> set = new TreeSet<>();
        for (Part p : parts) {
            set.add(p.start);
            set.add(p.end);
        }
        long[] out = new long[set.size()];
        int i = 0;
        for (long t : set) out[i++] = t;
        return out;
    }
}
