package com.docmind.api;

import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * "More like this": given one indexed chunk, the chunks nearest to it by embedding, so a
 * reader can follow related material without writing a query. The anchor chunk itself is
 * never in the result. Query parameters are checked here rather than by bean validation,
 * because they are plain method arguments, and a bad value answers 400 with the offending
 * field named.
 */
@RestController
@RequestMapping("/api/documents/{documentId}/chunks/{chunkIndex}/related")
public class RelatedChunksController {

    /** Largest page this endpoint returns, matching the search endpoint. */
    static final int MAX_LIMIT = 50;

    private final SearchService service;

    public RelatedChunksController(SearchService service) {
        this.service = service;
    }

    @GetMapping
    public List<SearchHit> related(
            @PathVariable UUID documentId,
            @PathVariable int chunkIndex,
            @RequestParam(defaultValue = "5") int limit) {
        if (chunkIndex < 0) {
            throw new InvalidRequestException("chunkIndex", "must not be negative");
        }
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new InvalidRequestException("limit", "must be between 1 and " + MAX_LIMIT);
        }
        return service.related(documentId, chunkIndex, limit);
    }
}
