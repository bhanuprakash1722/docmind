package com.docmind.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DocumentServiceTest {

    @Mock
    private DocumentRepository repository;

    @Mock
    private DocumentEventProducer eventProducer;

    @Mock
    private ChunkCountStore chunkCounts;

    @Mock
    private ChunkDeleteStore chunkDeletes;

    @InjectMocks
    private DocumentService service;

    @Test
    void createSavesAndReturnsDocument() {
        when(repository.save(any(Document.class))).thenAnswer(invocation -> invocation.getArgument(0));

        DocumentResponse response = service.create(new DocumentRequest("Kafka notes", "producers write records"));

        assertNotNull(response.id());
        assertEquals("Kafka notes", response.title());
        assertEquals("producers write records", response.body());
        assertNotNull(response.createdAt());
        verify(repository).save(any(Document.class));
        verify(eventProducer).publishDocumentCreated(any(Document.class));
    }

    @Test
    void createPublishesEventWithSavedDocument() {
        when(repository.save(any(Document.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.create(new DocumentRequest("t", "b"));

        verify(eventProducer).publishDocumentCreated(org.mockito.ArgumentMatchers.argThat(
                document -> "t".equals(document.getTitle()) && "b".equals(document.getBody())));
    }

    @Test
    void createStoresNormalizedTags() {
        when(repository.save(any(Document.class))).thenAnswer(invocation -> invocation.getArgument(0));

        DocumentResponse response = service.create(
                new DocumentRequest("Kafka notes", "body", List.of(" AI ", "Kafka", "ai")));

        assertEquals(List.of("ai", "kafka"), response.tags(),
                "tags are trimmed, lowercased and de-duplicated, first-seen order");
    }

    @Test
    void createWithoutTagsStoresNone() {
        when(repository.save(any(Document.class))).thenAnswer(invocation -> invocation.getArgument(0));

        DocumentResponse response = service.create(new DocumentRequest("t", "b"));

        assertEquals(List.of(), response.tags());
    }

    @Test
    void listReturnsAllDocuments() {
        when(repository.findAll()).thenReturn(List.of(new Document("a", "one"), new Document("b", "two")));

        List<DocumentResponse> documents = service.list();

        assertEquals(2, documents.size());
        assertEquals(List.of("a", "b"), documents.stream().map(DocumentResponse::title).toList());
    }

    @Test
    void getReturnsDocumentWhenPresent() {
        Document stored = new Document("a", "one");
        when(repository.findById(stored.getId())).thenReturn(Optional.of(stored));

        DocumentResponse response = service.get(stored.getId());

        assertEquals(stored.getId(), response.id());
        assertEquals("one", response.body());
    }

    @Test
    void getIncludesIndexingCounts() {
        Document stored = new Document("a", "one");
        when(repository.findById(stored.getId())).thenReturn(Optional.of(stored));
        when(chunkCounts.countFor(stored.getId())).thenReturn(new DocumentIndexing(3, 3));

        DocumentResponse response = service.get(stored.getId());

        assertEquals(new DocumentIndexing(3, 3), response.indexing());
    }

    @Test
    void listDoesNotPayForIndexingCounts() {
        when(repository.findAll()).thenReturn(List.of(new Document("a", "one")));

        List<DocumentResponse> documents = service.list();

        assertEquals(null, documents.get(0).indexing(), "the list skips the per-document count");
        verify(chunkCounts, never()).countFor(any());
    }

    @Test
    void getThrowsWhenMissing() {
        UUID id = UUID.randomUUID();
        when(repository.findById(id)).thenReturn(Optional.empty());

        assertThrows(DocumentNotFoundException.class, () -> service.get(id));
    }

    @Test
    void updateChangesTitleAndBody() {
        Document stored = new Document("old", "old body");
        when(repository.findById(stored.getId())).thenReturn(Optional.of(stored));
        when(repository.save(any(Document.class))).thenAnswer(invocation -> invocation.getArgument(0));

        DocumentResponse response = service.update(stored.getId(), new DocumentRequest("new", "new body"));

        assertEquals("new", response.title());
        assertEquals("new body", response.body());
    }

    @Test
    void updateReplacesTags() {
        Document stored = new Document("old", "old body", List.of("stale"));
        when(repository.findById(stored.getId())).thenReturn(Optional.of(stored));
        when(repository.save(any(Document.class))).thenAnswer(invocation -> invocation.getArgument(0));

        DocumentResponse response = service.update(stored.getId(),
                new DocumentRequest("new", "new body", List.of(" Fresh ")));

        assertEquals(List.of("fresh"), response.tags());
    }

    @Test
    void updateThrowsWhenMissing() {
        UUID id = UUID.randomUUID();
        when(repository.findById(id)).thenReturn(Optional.empty());

        assertThrows(DocumentNotFoundException.class, () -> service.update(id, new DocumentRequest("t", "b")));
    }

    @Test
    void reindexRepublishesTheEventForAKnownDocument() {
        Document stored = new Document("a", "one");
        when(repository.findById(stored.getId())).thenReturn(Optional.of(stored));

        ReindexResponse response = service.reindex(stored.getId());

        assertEquals(stored.getId(), response.documentId());
        assertEquals("requested", response.status(),
                "the indexer does the work, so the API only reports the request");
        verify(eventProducer).publishDocumentCreated(stored);
    }

    @Test
    void reindexThrowsWhenTheDocumentIsMissing() {
        UUID id = UUID.randomUUID();
        when(repository.findById(id)).thenReturn(Optional.empty());

        assertThrows(DocumentNotFoundException.class, () -> service.reindex(id));
        verify(eventProducer, never()).publishDocumentCreated(any(Document.class));
    }

    @Test
    void deleteRemovesExistingDocumentAndItsChunks() {
        Document stored = new Document("a", "one");
        when(repository.findById(stored.getId())).thenReturn(Optional.of(stored));

        service.delete(stored.getId());

        verify(repository).delete(stored);
        verify(chunkDeletes).deleteByDocumentId(stored.getId());
    }

    @Test
    void deleteThrowsWhenMissing() {
        UUID id = UUID.randomUUID();
        when(repository.findById(id)).thenReturn(Optional.empty());

        assertThrows(DocumentNotFoundException.class, () -> service.delete(id));
        verify(repository, never()).delete(any(Document.class));
        verify(chunkDeletes, never()).deleteByDocumentId(any(UUID.class));
    }
}
