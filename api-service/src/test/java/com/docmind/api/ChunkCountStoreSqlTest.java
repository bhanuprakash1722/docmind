package com.docmind.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.ResultSet;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/** Verifies the indexing-count query and its mapping without a database. */
class ChunkCountStoreSqlTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final ChunkCountStore store = new ChunkCountStore(jdbc);

    @Test
    @SuppressWarnings("unchecked")
    void countsChunksAndEmbeddedChunksForOneDocument() throws Exception {
        when(jdbc.queryForObject(anyString(), any(RowMapper.class), any(Object[].class)))
                .thenReturn(new DocumentIndexing(3, 2));

        UUID documentId = UUID.randomUUID();
        DocumentIndexing counts = store.countFor(documentId);

        assertEquals(new DocumentIndexing(3, 2), counts);
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).queryForObject(sql.capture(), any(RowMapper.class), eq(documentId));
        String issued = sql.getValue();
        assertTrue(issued.contains("count(*) AS chunks"), "counts every chunk");
        assertTrue(issued.contains("count(c.embedding) AS embedded"), "counts only the embedded ones");
        assertTrue(issued.contains("WHERE c.document_id = ?"), "one document at a time");
    }

    @Test
    @SuppressWarnings("unchecked")
    void mapsTheTwoCounts() throws Exception {
        when(jdbc.queryForObject(anyString(), any(RowMapper.class), any(Object[].class)))
                .thenReturn(new DocumentIndexing(0, 0));
        store.countFor(UUID.randomUUID());

        ArgumentCaptor<RowMapper<DocumentIndexing>> mapper = ArgumentCaptor.forClass(RowMapper.class);
        verify(jdbc).queryForObject(anyString(), mapper.capture(), any(Object[].class));

        ResultSet rs = mock(ResultSet.class);
        when(rs.getInt("chunks")).thenReturn(5);
        when(rs.getInt("embedded")).thenReturn(4);

        assertEquals(new DocumentIndexing(5, 4), mapper.getValue().mapRow(rs, 0));
    }
}
