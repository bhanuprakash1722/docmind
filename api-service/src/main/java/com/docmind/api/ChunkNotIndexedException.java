package com.docmind.api;

import java.util.UUID;

/**
 * The chunk is missing, or it exists but has no embedding yet, so it cannot anchor a
 * "more like this" lookup. Mapped to 404 by {@link ApiExceptionHandler}.
 */
public class ChunkNotIndexedException extends RuntimeException {

    public ChunkNotIndexedException(UUID documentId, int chunkIndex) {
        super("Chunk not indexed: document " + documentId + ", chunk " + chunkIndex);
    }
}
