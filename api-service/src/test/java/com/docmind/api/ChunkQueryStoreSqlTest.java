package com.docmind.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.ResultSet;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/**
 * Verifies the chunk-listing SQL without a database: the columns read, the chunk order and
 * the row mapping (preview, length, keywords, embedded flag).
 */
class ChunkQueryStoreSqlTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final ChunkQueryStore store = new ChunkQueryStore(jdbc);

    @Test
    @SuppressWarnings("unchecked")
    void listsChunksOfOneDocumentInChunkOrder() {
        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.of());

        UUID documentId = UUID.randomUUID();
        store.findByDocumentId(documentId);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).query(sql.capture(), any(RowMapper.class), eq(documentId));
        String issued = sql.getValue();
        assertTrue(issued.contains("c.chunk_index, c.content, c.keywords"), "reads what the listing shows");
        assertTrue(issued.contains("(c.embedding IS NOT NULL) AS indexed"), "says whether the chunk is searchable");
        assertTrue(issued.contains("WHERE c.document_id = ?"), "one document at a time");
        assertTrue(issued.contains("ORDER BY c.chunk_index"), "chunks come back in document order");
    }

    @Test
    @SuppressWarnings("unchecked")
    void mapsPreviewLengthKeywordsAndEmbeddedFlag() throws Exception {
        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.of());
        store.findByDocumentId(UUID.randomUUID());

        ArgumentCaptor<RowMapper<ChunkSummary>> mapper = ArgumentCaptor.forClass(RowMapper.class);
        verify(jdbc).query(anyString(), mapper.capture(), any(Object[].class));

        ResultSet rs = mock(ResultSet.class);
        when(rs.getInt("chunk_index")).thenReturn(2);
        when(rs.getString("content")).thenReturn("Kafka consumers read events at their own pace.");
        when(rs.getBoolean("indexed")).thenReturn(true);
        java.sql.Array keywords = mock(java.sql.Array.class);
        when(keywords.getArray()).thenReturn(new String[] {"consumers", "events"});
        when(rs.getArray("keywords")).thenReturn(keywords);

        ChunkSummary summary = mapper.getValue().mapRow(rs, 0);

        assertEquals(new ChunkSummary(2, "Kafka consumers read events at their own pace.", 46,
                List.of("consumers", "events"), true), summary);
        assertTrue(summary.indexed());
    }

    @Test
    @SuppressWarnings("unchecked")
    void aMissingKeywordsArrayReadsAsEmptyAndUnembedded() throws Exception {
        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.of());
        store.findByDocumentId(UUID.randomUUID());

        ArgumentCaptor<RowMapper<ChunkSummary>> mapper = ArgumentCaptor.forClass(RowMapper.class);
        verify(jdbc).query(anyString(), mapper.capture(), any(Object[].class));

        ResultSet rs = mock(ResultSet.class);
        when(rs.getInt("chunk_index")).thenReturn(0);
        when(rs.getString("content")).thenReturn("not embedded yet");
        when(rs.getBoolean("indexed")).thenReturn(false);

        ChunkSummary summary = mapper.getValue().mapRow(rs, 0);

        assertEquals(List.of(), summary.keywords());
        assertFalse(summary.indexed());
        assertEquals("not embedded yet", summary.preview());
    }
}
