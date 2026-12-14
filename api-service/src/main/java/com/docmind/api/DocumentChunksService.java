package com.docmind.api;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Lists what a document was split into. The document itself must exist: an unknown id is a
 * 404, while a known document that has not been indexed yet answers with an empty list.
 */
@Service
public class DocumentChunksService {

    private final DocumentRepository documents;
    private final ChunkQueryStore chunks;

    public DocumentChunksService(DocumentRepository documents, ChunkQueryStore chunks) {
        this.documents = documents;
        this.chunks = chunks;
    }

    public List<ChunkSummary> chunks(UUID documentId) {
        if (!documents.existsById(documentId)) {
            throw new DocumentNotFoundException(documentId);
        }
        return chunks.findByDocumentId(documentId);
    }
}
