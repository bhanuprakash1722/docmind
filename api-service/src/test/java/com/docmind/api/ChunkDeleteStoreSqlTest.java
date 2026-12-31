package com.docmind.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The delete a document's removal depends on: one statement, scoped to the document, so it
 * cannot touch another document's chunks.
 */
class ChunkDeleteStoreSqlTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final ChunkDeleteStore store = new ChunkDeleteStore(jdbc);

    @Test
    void deletesOnlyThatDocumentsChunks() {
        UUID documentId = UUID.randomUUID();
        when(jdbc.update(anyString(), eq(documentId))).thenReturn(4);

        assertEquals(4, store.deleteByDocumentId(documentId));

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).update(sql.capture(), eq(documentId));
        assertEquals("DELETE FROM chunks WHERE document_id = ?", sql.getValue(),
                "scoped to one document, and nothing else in the statement");
    }
}
