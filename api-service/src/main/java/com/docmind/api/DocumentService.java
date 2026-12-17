package com.docmind.api;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DocumentService {

    private final DocumentRepository repository;
    private final DocumentEventProducer eventProducer;
    private final ChunkCountStore chunkCounts;

    public DocumentService(DocumentRepository repository, DocumentEventProducer eventProducer,
            ChunkCountStore chunkCounts) {
        this.repository = repository;
        this.eventProducer = eventProducer;
        this.chunkCounts = chunkCounts;
    }

    public DocumentResponse create(DocumentRequest request) {
        Document document = repository.save(new Document(request.title(), request.body(), request.tags()));
        eventProducer.publishDocumentCreated(document);
        return DocumentResponse.from(document);
    }

    public List<DocumentResponse> list() {
        return repository.findAll().stream().map(DocumentResponse::from).toList();
    }

    /** A single document, with how far its indexing has got. */
    public DocumentResponse get(UUID id) {
        Document document = find(id);
        return DocumentResponse.from(document).withIndexing(chunkCounts.countFor(id));
    }

    @Transactional
    public DocumentResponse update(UUID id, DocumentRequest request) {
        Document document = find(id);
        document.update(request.title(), request.body(), request.tags());
        return DocumentResponse.from(repository.save(document));
    }

    /**
     * Republishes the document-created event so the indexer re-chunks, re-embeds and
     * re-tags the document. Indexing is idempotent on (document id, chunk index), so a
     * repeat is safe. The publish itself is fire-and-forget, so this reports that the
     * reindex was requested, not that it finished.
     */
    public ReindexResponse reindex(UUID id) {
        Document document = find(id);
        eventProducer.publishDocumentCreated(document);
        return ReindexResponse.requested(document.getId());
    }

    public void delete(UUID id) {
        repository.delete(find(id));
    }

    private Document find(UUID id) {
        return repository.findById(id).orElseThrow(() -> new DocumentNotFoundException(id));
    }
}
