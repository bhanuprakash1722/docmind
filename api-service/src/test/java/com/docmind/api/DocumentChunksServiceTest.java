package com.docmind.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DocumentChunksServiceTest {

    private final DocumentRepository documents = mock(DocumentRepository.class);
    private final ChunkQueryStore chunks = mock(ChunkQueryStore.class);
    private final DocumentChunksService service = new DocumentChunksService(documents, chunks);

    @Test
    void returnsTheChunksOfAKnownDocument() {
        UUID documentId = UUID.randomUUID();
        List<ChunkSummary> rows = List.of(
                new ChunkSummary(0, "first chunk", 11, List.of("kafka"), true));
        when(documents.existsById(documentId)).thenReturn(true);
        when(chunks.findByDocumentId(documentId)).thenReturn(rows);

        assertEquals(rows, service.chunks(documentId));
    }

    @Test
    void anUnindexedDocumentAnswersWithNoChunks() {
        UUID documentId = UUID.randomUUID();
        when(documents.existsById(documentId)).thenReturn(true);
        when(chunks.findByDocumentId(documentId)).thenReturn(List.of());

        assertEquals(List.of(), service.chunks(documentId));
    }

    @Test
    void anUnknownDocumentIsNotFound() {
        UUID documentId = UUID.randomUUID();
        when(documents.existsById(documentId)).thenReturn(false);

        assertThrows(DocumentNotFoundException.class, () -> service.chunks(documentId));
        verify(chunks, never()).findByDocumentId(documentId);
    }
}
