package com.docmind.indexer;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Extractive keyword tagging: picks the most frequent meaningful words of a chunk.
 * Words are lowercased runs of letters/digits, at least 3 characters, not in a small
 * English stopword list. Ranked by frequency; ties keep first-occurrence order, so the
 * result is deterministic. No model involved - it only reuses words already in the text.
 */
public class KeywordExtractor {

    public static final int DEFAULT_MAX_KEYWORDS = 5;

    private static final Set<String> STOPWORDS = new HashSet<>(List.of(
            "the", "and", "for", "are", "but", "not", "you", "all", "any", "can", "had", "her",
            "was", "one", "our", "out", "has", "his", "how", "its", "may", "who", "did", "get",
            "use", "used", "using", "this", "that", "with", "from", "they", "them", "then",
            "than", "there", "their", "these", "those", "have", "will", "would", "could",
            "should", "been", "were", "what", "when", "where", "which", "while", "about",
            "into", "over", "also", "some", "such", "each", "more", "most", "other", "only",
            "very", "just", "like", "make", "makes", "made", "many", "much", "your", "yours",
            "does", "doing", "done", "being", "both", "same", "so", "because", "between",
            "after", "before", "under", "again", "once", "here", "why", "per", "via"));

    private final int maxKeywords;

    public KeywordExtractor() {
        this(DEFAULT_MAX_KEYWORDS);
    }

    public KeywordExtractor(int maxKeywords) {
        if (maxKeywords < 1) {
            throw new IllegalArgumentException("maxKeywords must be positive");
        }
        this.maxKeywords = maxKeywords;
    }

    public List<String> extract(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        Map<String, Integer> counts = new LinkedHashMap<>();
        StringBuilder word = new StringBuilder();
        String lower = text.toLowerCase(Locale.ROOT);
        for (int i = 0; i <= lower.length(); i++) {
            char ch = i < lower.length() ? lower.charAt(i) : ' ';
            if (Character.isLetterOrDigit(ch)) {
                word.append(ch);
            } else if (word.length() > 0) {
                String token = word.toString();
                word.setLength(0);
                if (token.length() >= 3 && !STOPWORDS.contains(token) && isStorable(token)) {
                    counts.merge(token, 1, Integer::sum);
                }
            }
        }
        List<Map.Entry<String, Integer>> entries = new ArrayList<>(counts.entrySet());
        // List.sort is stable, so equal counts keep first-occurrence order.
        entries.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
        return entries.stream().limit(maxKeywords).map(Map.Entry::getKey).toList();
    }

    /** Keeps keywords ASCII alphanumeric so they are safe in a Postgres array literal. */
    private static boolean isStorable(String token) {
        for (int i = 0; i < token.length(); i++) {
            char ch = token.charAt(i);
            if (!((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9'))) {
                return false;
            }
        }
        return true;
    }
}
