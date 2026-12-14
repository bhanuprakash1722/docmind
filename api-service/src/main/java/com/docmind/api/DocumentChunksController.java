package com.docmind.api;

import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The chunks of one document, in order, with a preview, the keyword tags and whether each
 * chunk has been embedded yet. A client uses this to find the chunk index that the
 * "more like this" endpoint needs.
 */
@RestController
@RequestMapping("/api/documents/{documentId}/chunks")
public class DocumentChunksController {

    private final DocumentChunksService service;

    public DocumentChunksController(DocumentChunksService service) {
        this.service = service;
    }

    @GetMapping
    public List<ChunkSummary> chunks(@PathVariable UUID documentId) {
        return service.chunks(documentId);
    }
}
