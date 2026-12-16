package com.docmind.api;

import java.util.Locale;

/**
 * How search ranks hits.
 *
 * <ul>
 *   <li>{@link #SEMANTIC} embeds the query and ranks chunks by cosine similarity.</li>
 *   <li>{@link #HYBRID} reranks a vector candidate window by cosine similarity blended with
 *       word overlap.</li>
 *   <li>{@link #KEYWORD} skips the embedding entirely and ranks by word overlap, so chunks
 *       that have not been indexed yet can still be found.</li>
 * </ul>
 */
public enum SearchMode {

    SEMANTIC,
    HYBRID,
    KEYWORD;

    /** The mode named by {@code value}, or null when it is absent; an unknown name is a 400. */
    static SearchMode parse(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new InvalidRequestException("mode", "must be one of semantic, hybrid, keyword");
        }
    }
}
