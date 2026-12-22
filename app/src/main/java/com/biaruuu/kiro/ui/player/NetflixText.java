package com.biaruuu.kiro.ui.player;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The punctuation rules of Netflix's style guides that can be applied to a finished caption without changing
 * its words. Each change is {from, to, replacement}, so the caller can keep the text's styling.
 */
public final class NetflixText {
    private NetflixText() {}

    public static final class Change {
        public final int from, to;
        public final String with;

        Change(int from, int to, String with) {
            this.from = from;
            this.to = to;
            this.with = with;
        }
    }

    private static final class Rule {
        final Pattern find;
        final String with;

        Rule(String find, String with) {
            this.find = Pattern.compile(find);
            this.with = with;
        }
    }

    private static final Rule[] ALL = {
        new Rule("\\.\\.\\.", "\u2026"),
        new Rule("(?<=\\S) {2,}(?=\\S)", " "),
        // A caption that starts mid-sentence: no space after the ellipsis. Inside a line: one space after it.
        new Rule("(?m)(?<=^\u2026) +", ""),
        new Rule("(?<=\\p{L}\u2026)(?=\\p{L})", " "),
        new Rule("!\\?", "?!"),
        new Rule("(?<=[\u266a\u266b])(?=[^\\s\u266a\u266b])", " "),
        new Rule("(?<=[^\\s\u266a\u266b])(?=[\u266a\u266b])", " "),
    };

    /** Interruptions: "--" in English, an em dash in Filipino. */
    private static final Rule ENGLISH = new Rule("(?<=\\S)[\u2013\u2014](?=[ \\t]*(\\r?\\n|$))", "--");
    private static final Rule FILIPINO = new Rule("(?<=[^\\s-])--(?=[ \\t]*(\\r?\\n|$))", "\u2014");
    /** Filipino lyric lines end only with "?" or "!". */
    private static final Rule LYRIC_END = new Rule("(?<![.,])[.,](?=[ \\t]*[\u266a\u266b]?[ \\t]*(\\r?\\n|$))", "");

    public static boolean isLyric(String line) {
        return line.indexOf('\u266a') >= 0 || line.indexOf('\u266b') >= 0;
    }

    private static boolean filipino(String language) {
        return "fil".equals(language) || "tl".equals(language) || "tgl".equals(language);
    }

    /** The rules in the order to apply them; each is matched against the text left by the one before. */
    public static int rules(String language, boolean lyric) {
        return ordered(language, lyric).size();
    }

    private static List<Rule> ordered(String language, boolean lyric) {
        List<Rule> out = new ArrayList<>(java.util.Arrays.asList(ALL));
        if ("en".equals(language) || "eng".equals(language)) out.add(ENGLISH);
        if (filipino(language)) {
            out.add(FILIPINO);
            if (lyric) out.add(LYRIC_END);
        }
        return out;
    }

    /** Changes for rule number [rule], last first, so they can be applied one after another. */
    public static List<Change> changes(String text, String language, int rule) {
        Rule r = ordered(language, isLyric(text)).get(rule);
        List<Change> out = new ArrayList<>();
        Matcher m = r.find.matcher(text);
        while (m.find()) out.add(0, new Change(m.start(), m.end(), r.with));
        return out;
    }

    /** Where Filipino lyric lines start with a small letter, the places to capitalise. */
    public static List<Integer> lyricCapitals(String text, String language) {
        List<Integer> out = new ArrayList<>();
        if (!filipino(language)) return out;
        Matcher m = Pattern.compile("(?m)^[\u266a\u266b][ \\t]*(\\p{Ll})").matcher(text);
        while (m.find()) out.add(m.start(1));
        return out;
    }
}
