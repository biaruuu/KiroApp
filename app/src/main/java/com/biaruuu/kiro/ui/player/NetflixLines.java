package com.biaruuu.kiro.ui.player;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Line breaking from Netflix's Timed Text Style Guides (General, English USA, Filipino):
 * 42 characters a line, two lines, one line when it fits, bottom-heavy, break after punctuation and
 * before conjunctions or prepositions, never between an article and its noun, a pronoun and its verb,
 * an auxiliary or negation and its verb, or a first and last name.
 */
public final class NetflixLines {
    public static final int MAX_CHARS = 42;

    private NetflixLines() {}

    private static Set<String> words(String list) {
        return new HashSet<>(Arrays.asList(list.split(" ")));
    }

    /** A line may start with these: conjunctions and prepositions. */
    private static final Set<String> BREAK_BEFORE = words(
            "and but or nor so yet because if when while although though unless until since than whether "
            + "of to in on at by for with from about into over under after before between through without against toward towards "
            + "at pero ngunit kasi dahil kung para o habang kapag nang upang kaya pati maging");

    /** A line may not end with these: they belong to the word that follows. */
    private static final Set<String> KEEP_WITH_NEXT = words(
            "a an the this that these those my your his her its our their "
            + "i you he she it we they "
            + "am is are was were be been being do does did have has had will would can could shall should may might must "
            + "not no never don't doesn't didn't won't can't couldn't isn't aren't wasn't weren't i'm you're we're they're i'll i've "
            + "mr mr. mrs mrs. ms ms. dr dr. "
            + "ang ng sa si ni kay mga hindi di huwag wag may wala isang");

    /** Index of the space to turn into a line break, or -1 to keep one line. */
    public static int breakAt(String text) {
        int n = text.length();
        if (n <= MAX_CHARS) return -1;
        int best = -1;
        double bestScore = Double.MAX_VALUE;
        for (int i = 1; i < n - 1; i++) {
            if (text.charAt(i) != ' ') continue;
            int top = i;
            int bottom = n - i - 1;
            double score = Math.abs(top - bottom);
            if (top > MAX_CHARS || bottom > MAX_CHARS) score += 1000 + Math.max(top, bottom);
            if (top > bottom) score += (top - bottom) * 0.5;
            String before = text.substring(text.lastIndexOf(' ', i - 1) + 1, i);
            int end = text.indexOf(' ', i + 1);
            String after = text.substring(i + 1, end < 0 ? n : end);
            char last = before.isEmpty() ? ' ' : before.charAt(before.length() - 1);
            boolean punctuated = ",.!?;:\u2026\u2014\"".indexOf(last) >= 0;
            if (punctuated) score -= 18;
            if (BREAK_BEFORE.contains(bare(after))) score -= 10;
            if (!punctuated && KEEP_WITH_NEXT.contains(bare(before))) score += 25;
            if (!punctuated && isName(text, i, before, after)) score += 25;
            if (spaces(text, 0, i) < 2) score += 15;
            if (score < bestScore) {
                bestScore = score;
                best = i;
            }
        }
        return best;
    }

    /** Two capitalised words in the middle of a sentence are read as one name. */
    private static boolean isName(String text, int space, String before, String after) {
        int start = space - before.length();
        boolean opensSentence = start == 0 || (start >= 2 && ".!?\u2026".indexOf(text.charAt(start - 2)) >= 0);
        return !opensSentence && before.length() > 1 && after.length() > 1
                && Character.isUpperCase(before.charAt(0)) && Character.isUpperCase(after.charAt(0));
    }

    private static int spaces(String s, int from, int to) {
        int count = 0;
        for (int i = from; i < to; i++) if (s.charAt(i) == ' ') count++;
        return count;
    }

    private static String bare(String word) {
        return word.toLowerCase(java.util.Locale.ROOT).replace('\u2019', '\'').replaceAll("^[^a-z']+|[^a-z'.]+$", "");
    }
}
