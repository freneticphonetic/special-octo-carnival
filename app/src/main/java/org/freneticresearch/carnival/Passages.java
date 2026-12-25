package org.freneticresearch.carnival;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Lossless source spans. Character limit is conservative, not a guaranteed duration bound. */
public final class Passages {
    private Passages() {}
    public static List<String> split(String text, int limit) {
        if (limit < 2) throw new IllegalArgumentException("limit");
        List<String> result = new ArrayList<>();
        BreakIterator sentences = BreakIterator.getSentenceInstance(Locale.ENGLISH);
        sentences.setText(text);
        int start = 0;
        while (start < text.length()) {
            int end = Math.min(text.length(), start + limit);
            if (end < text.length()) {
                int sentence = sentences.preceding(end + 1);
                if (sentence > start) end = sentence;
                else {
                    int space = end;
                    while (space > start && !Character.isWhitespace(text.charAt(space - 1))) space--;
                    if (space > start) end = space;
                }
                if (Character.isHighSurrogate(text.charAt(end - 1))) end--;
            }
            result.add(text.substring(start, end));
            start = end;
        }
        return result;
    }
}
