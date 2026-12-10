package com.docmind.api;

import java.util.List;
import java.util.UUID;

/**
 * One search result: a chunk whose embedding is near the query embedding.
 *
 * <p>{@code vectorScore} is cosine similarity (1 - cosine distance), so higher is better
 * and identical vectors score 1.0. {@code keywords} are the extractive tags the
 * indexer-service stored for the chunk (empty until the chunk is indexed).
 * {@code score} is the value the hit was ranked by: the cosine similarity in semantic
 * search, and the blended vector/lexical score in hybrid search, where
 * {@code lexicalScore} shows the lexical component (0 in semantic search).
 */
public record SearchHit(
        UUID documentId,
        String title,
        int chunkIndex,
        String content,
        List<String> keywords,
        double score,
        double vectorScore,
        double lexicalScore) {

    public SearchHit {
        keywords = keywords == null ? List.of() : List.copyOf(keywords);
    }

    /** A hit ranked by cosine similarity alone, with no keywords. */
    public SearchHit(UUID documentId, String title, int chunkIndex, String content, double score) {
        this(documentId, title, chunkIndex, content, List.of(), score, score, 0.0);
    }
}
