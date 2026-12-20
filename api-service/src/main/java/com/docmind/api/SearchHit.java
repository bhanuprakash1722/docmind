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
 * {@code snippet} is the chunk sentence that best matches the query, filled in by
 * {@link SearchService} for every hit. {@code explanation} is null unless the request asked
 * for one, in which case it names the query words the chunk and its keyword tags contain.
 */
public record SearchHit(
        UUID documentId,
        String title,
        int chunkIndex,
        String content,
        List<String> keywords,
        double score,
        double vectorScore,
        double lexicalScore,
        Snippet snippet,
        Explanation explanation) {

    public SearchHit {
        keywords = keywords == null ? List.of() : List.copyOf(keywords);
    }

    /** A hit ranked by cosine similarity alone, with no keywords, snippet or explanation. */
    public SearchHit(UUID documentId, String title, int chunkIndex, String content, double score) {
        this(documentId, title, chunkIndex, content, List.of(), score, score, 0.0, null, null);
    }

    /** The same hit with a different score pair, still without a snippet or explanation. */
    public SearchHit(UUID documentId, String title, int chunkIndex, String content,
            List<String> keywords, double score, double vectorScore, double lexicalScore) {
        this(documentId, title, chunkIndex, content, keywords, score, vectorScore, lexicalScore,
                null, null);
    }

    /** The same hit with a snippet, before any explanation is attached. */
    public SearchHit(UUID documentId, String title, int chunkIndex, String content,
            List<String> keywords, double score, double vectorScore, double lexicalScore,
            Snippet snippet) {
        this(documentId, title, chunkIndex, content, keywords, score, vectorScore, lexicalScore,
                snippet, null);
    }

    /** The same hit with why it matched attached. */
    public SearchHit withExplanation(Explanation why) {
        return new SearchHit(documentId, title, chunkIndex, content, keywords, score, vectorScore,
                lexicalScore, snippet, why);
    }
}
