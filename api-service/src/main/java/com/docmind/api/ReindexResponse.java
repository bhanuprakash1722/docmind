package com.docmind.api;

import java.util.UUID;

/**
 * Answer to a reindex request. {@code status} is "requested": the event has been handed to
 * Kafka, and indexing happens in the indexer-service, so this endpoint cannot report when
 * the chunks are ready.
 */
public record ReindexResponse(UUID documentId, String status) {

    public static final String REQUESTED = "requested";

    public static ReindexResponse requested(UUID documentId) {
        return new ReindexResponse(documentId, REQUESTED);
    }
}
