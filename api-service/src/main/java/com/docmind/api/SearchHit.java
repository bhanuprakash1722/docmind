package com.docmind.api;

import java.util.UUID;

/**
 * One search result: a chunk whose embedding is near the query embedding. {@code score}
 * is cosine similarity (1 - cosine distance), so higher is better and identical vectors
 * score 1.0.
 */
public record SearchHit(UUID documentId, String title, int chunkIndex, String content, double score) {
}
