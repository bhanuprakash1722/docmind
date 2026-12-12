package com.docmind.api;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The lexical half of hybrid search: how much of the query's content appears word for
 * word in a chunk. No model and no second SQL ranking - the candidate window is a few
 * hundred chunks, so tokenizing them in memory is cheaper than asking PostgreSQL for a
 * text index, and the score stays easy to reason about: it is a share between 0 and 1.
 *
 * <p>Words are compared whole, so a query term only counts when it appears as its own
 * word: "read" does not match inside "already". A query with no content words left
 * after stopword removal scores 0 everywhere, which leaves the vector order untouched.
 */
final class LexicalScore {

    /** Short English function words that carry no retrieval signal of their own. */
    private static final Set<String> STOPWORDS = Set.of(
            "the", "and", "for", "are", "but", "not", "you", "all", "any", "can", "had",
            "her", "was", "one", "our", "out", "has", "how", "its", "who", "did", "why",
            "with", "from", "that", "this", "what", "when", "where", "which", "while",
            "into", "than", "then", "them", "they", "there", "these", "those", "your",
            "about", "after", "before", "does", "have", "just", "like", "more", "most",
            "over", "such", "some", "only", "also", "been", "being", "each", "other",
            "should", "would", "could", "will", "shall", "may", "might", "must", "their");

    /** Anything that is not a letter or digit separates words. */
    private static final Pattern SEPARATORS = Pattern.compile("[^\\p{Alnum}]+");

    private LexicalScore() {
    }

    /**
     * Distinct lowercase content words of the query, in first-occurrence order: tokens of
     * 3 or more characters with stopwords removed.
     */
    static List<String> queryTerms(String query) {
        if (query == null) {
            return List.of();
        }
        Set<String> terms = new LinkedHashSet<>();
        for (String token : SEPARATORS.split(query.toLowerCase(Locale.ROOT))) {
            if (token.length() >= 3 && !STOPWORDS.contains(token)) {
                terms.add(token);
            }
        }
        return List.copyOf(terms);
    }

    /** The subset of {@code terms} present as whole words in {@code text}, in term order. */
    static List<String> presentTerms(List<String> terms, String text) {
        if (terms == null || terms.isEmpty() || text == null || text.isEmpty()) {
            return List.of();
        }
        Set<String> words = words(text);
        return terms.stream().filter(words::contains).toList();
    }

    /** Share of {@code terms} that appear as whole words in {@code text}, from 0 to 1. */
    static double overlap(List<String> terms, String text) {
        if (terms == null || terms.isEmpty()) {
            return 0.0;
        }
        return (double) presentTerms(terms, text).size() / terms.size();
    }

    /** Distinct lowercase words of {@code text}. */
    private static Set<String> words(String text) {
        Set<String> words = new LinkedHashSet<>();
        for (String token : SEPARATORS.split(text.toLowerCase(Locale.ROOT))) {
            if (!token.isEmpty()) {
                words.add(token);
            }
        }
        return words;
    }
}
