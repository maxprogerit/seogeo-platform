package com.seogeo.content;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Near-duplicate detection with word 5-gram shingles and Jaccard similarity. */
public final class Similarity {

    static final int SHINGLE = 5;

    private Similarity() {
    }

    public static Set<String> shingles(String text) {
        String[] words = text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}\\s]", " ").trim().split("\\s+");
        Set<String> out = new HashSet<>();
        for (int i = 0; i + SHINGLE <= words.length; i++) {
            out.add(String.join(" ", java.util.Arrays.copyOfRange(words, i, i + SHINGLE)));
        }
        return out;
    }

    public static double jaccard(Set<String> a, Set<String> b) {
        if (a.isEmpty() || b.isEmpty()) {
            return 0;
        }
        Set<String> smaller = a.size() <= b.size() ? a : b;
        Set<String> larger = smaller == a ? b : a;
        long inter = smaller.stream().filter(larger::contains).count();
        return (double) inter / (a.size() + b.size() - inter);
    }
}
