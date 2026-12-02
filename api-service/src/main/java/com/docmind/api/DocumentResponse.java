package com.docmind.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record DocumentResponse(UUID id, String title, String body, List<String> tags, Instant createdAt) {

    public DocumentResponse(UUID id, String title, String body, Instant createdAt) {
        this(id, title, body, List.of(), createdAt);
    }

    public static DocumentResponse from(Document document) {
        return new DocumentResponse(document.getId(), document.getTitle(), document.getBody(),
                List.copyOf(document.getTags()), document.getCreatedAt());
    }
}
