package com.docmind.api;

import java.util.List;
import java.util.UUID;

/**
 * One search result: a chunk whose embedding is near the query embedding.
 *
 * <p>{@code vectorScore} is cosine similarity (1 - cosine distance), so higher is better
 * and identical vectors score 1.0. {@code keywords} are the extractive tags the
 * indexer-service stored for the chunk (empty until the chunk is indexed), and {@code tags}
 * are the document's own user-assigned labels, carried so a hit can show why a tag filter
 * matched it and so facets can be counted from the rows a search already fetched.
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
        List<String> tags,
        double score,
        double vectorScore,
        double lexicalScore,
        Snippet snippet,
        Explanation explanation) {

    public SearchHit {
        keywords = keywords == null ? List.of() : List.copyOf(keywords);
        tags = tags == null ? List.of() : List.copyOf(tags);
    }

    /** A hit ranked by cosine similarity alone, with no labels, snippet or explanation. */
    public SearchHit(UUID documentId, String title, int chunkIndex, String content, double score) {
        this(documentId, title, chunkIndex, content, List.of(), List.of(), score, score, 0.0,
                null, null);
    }

    /** The same hit with its chunk keywords and score pair, still without a snippet. */
    public SearchHit(UUID documentId, String title, int chunkIndex, String content,
            List<String> keywords, double score, double vectorScore, double lexicalScore) {
        this(documentId, title, chunkIndex, content, keywords, List.of(), score, vectorScore,
                lexicalScore, null, null);
    }

    /** The same hit with a snippet, before any explanation is attached. */
    public SearchHit(UUID documentId, String title, int chunkIndex, String content,
            List<String> keywords, double score, double vectorScore, double lexicalScore,
            Snippet snippet) {
        this(documentId, title, chunkIndex, content, keywords, List.of(), score, vectorScore,
                lexicalScore, snippet, null);
    }

    /** The same hit with a snippet and an explanation. */
    public SearchHit(UUID documentId, String title, int chunkIndex, String content,
            List<String> keywords, double score, double vectorScore, double lexicalScore,
            Snippet snippet, Explanation explanation) {
        this(documentId, title, chunkIndex, content, keywords, List.of(), score, vectorScore,
                lexicalScore, snippet, explanation);
    }

    /** The same hit with the document's tags attached. */
    public SearchHit withTags(List<String> documentTags) {
        return new SearchHit(documentId, title, chunkIndex, content, keywords, documentTags, score,
                vectorScore, lexicalScore, snippet, explanation);
    }

    /** The same hit with a different score pair, keeping its tags. */
    public SearchHit withScores(double newScore, double newVectorScore, double newLexicalScore) {
        return new SearchHit(documentId, title, chunkIndex, content, keywords, tags, newScore,
                newVectorScore, newLexicalScore, snippet, explanation);
    }

    /** The same hit with a snippet attached, keeping everything else. */
    public SearchHit withSnippet(Snippet newSnippet) {
        return new SearchHit(documentId, title, chunkIndex, content, keywords, tags, score,
                vectorScore, lexicalScore, newSnippet, explanation);
    }

    /** The same hit with why it matched attached. */
    public SearchHit withExplanation(Explanation why) {
        return new SearchHit(documentId, title, chunkIndex, content, keywords, tags, score,
                vectorScore, lexicalScore, snippet, why);
    }
}
