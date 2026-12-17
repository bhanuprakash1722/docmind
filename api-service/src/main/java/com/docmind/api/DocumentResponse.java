package com.docmind.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A document as the API returns it. {@code indexing} is filled on a single-document read
 * only: it costs an extra count query per document, which the list deliberately does not
 * pay, so it is null there.
 */
public record DocumentResponse(UUID id, String title, String body, List<String> tags,
        Instant createdAt, DocumentIndexing indexing) {

    public DocumentResponse(UUID id, String title, String body, Instant createdAt) {
        this(id, title, body, List.of(), createdAt, null);
    }

    public DocumentResponse(UUID id, String title, String body, List<String> tags, Instant createdAt) {
        this(id, title, body, tags, createdAt, null);
    }

    public static DocumentResponse from(Document document) {
        return new DocumentResponse(document.getId(), document.getTitle(), document.getBody(),
                List.copyOf(document.getTags()), document.getCreatedAt(), null);
    }

    /** The same document with its indexing counts attached. */
    public DocumentResponse withIndexing(DocumentIndexing counts) {
        return new DocumentResponse(id, title, body, tags, createdAt, counts);
    }
}
