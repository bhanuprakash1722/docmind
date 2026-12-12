package com.docmind.api;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Picks the sentence of a chunk that best answers the query, so a hit can be scanned
 * instead of read in full. Extractive and deterministic, no model involved: the sentence
 * with the largest share of the query's content words wins, the earliest sentence wins a
 * tie, and a chunk where nothing matches falls back to its first sentence. Long sentences
 * are cut at a word boundary.
 */
final class SnippetExtractor {

    /** Longest snippet kept, ellipsis included. */
    static final int MAX_LENGTH = 240;

    private static final String ELLIPSIS = "...";

    /** A sentence ends after . ! or ? followed by whitespace, or at a line break. */
    private static final Pattern SENTENCE_BREAK = Pattern.compile("(?<=[.!?])\\s+|\\R+");

    private SnippetExtractor() {
    }

    /** The snippet for one chunk: its best sentence and the query terms that sentence holds. */
    static Snippet of(String content, List<String> terms) {
        if (content == null || content.isBlank()) {
            return new Snippet("", List.of());
        }
        List<String> sentences = sentences(content);
        String best = sentences.get(0);
        double bestOverlap = -1;
        for (String sentence : sentences) {
            double overlap = LexicalScore.overlap(terms, sentence);
            if (overlap > bestOverlap) {
                bestOverlap = overlap;
                best = sentence;
            }
        }
        return new Snippet(truncate(best), LexicalScore.presentTerms(terms, best));
    }

    /** Non-empty sentences in document order; the whole content when it has no breaks. */
    static List<String> sentences(String content) {
        List<String> sentences = new ArrayList<>();
        for (String part : SENTENCE_BREAK.split(content)) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                sentences.add(trimmed);
            }
        }
        return sentences.isEmpty() ? List.of(content.trim()) : sentences;
    }

    /** The sentence unchanged, or cut at a word boundary with an ellipsis. */
    static String truncate(String sentence) {
        if (sentence.length() <= MAX_LENGTH) {
            return sentence;
        }
        int limit = MAX_LENGTH - ELLIPSIS.length();
        int cut = sentence.lastIndexOf(' ', limit);
        if (cut <= 0) {
            cut = limit;
        }
        return sentence.substring(0, cut).trim() + ELLIPSIS;
    }
}
