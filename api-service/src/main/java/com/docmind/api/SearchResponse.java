package com.docmind.api;

import java.util.List;

/**
 * The answer to a search: the hits, and how long they took to produce.
 *
 * <p>{@code tookMs} covers the whole request inside the service - embedding the query,
 * the database query, ranking, snippets and explanations. {@code embeddingMs} and
 * {@code queryMs} are the two halves worth separating: the local model is the expensive
 * part of a semantic search, and the query is the part that grows with the index.
 * {@code embeddingMs} is 0 in keyword mode, which computes no embedding, and the two do
 * not add up to {@code tookMs}: the rest is ranking and snippet work in this process.
 *
 * <p>Times are milliseconds rounded to three decimals, measured on the monotonic clock,
 * so they are wall-clock duration and not an estimate.
 */
public record SearchResponse(double tookMs, double embeddingMs, double queryMs,
        List<SearchHit> hits) {

    public SearchResponse {
        hits = hits == null ? List.of() : List.copyOf(hits);
    }
}
