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
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/**
 * Verifies the search SQL contract without a database: the pgvector cosine operator and
 * its parameters, the exclusion of un-embedded chunks, the limit binding, and the row
 * mapping. Actual ranking is covered against real pgvector by {@code SearchRankingIT}.
 */
class SearchStoreSqlTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final SearchStore store = new SearchStore(jdbc);

    @Test
    @SuppressWarnings("unchecked")
    void findNearestIssuesCosineTopKQueryWithVectorLiteralAndLimit() {
        when(jdbc.query(anyString(), any(RowMapper.class), any(), any(), any()))
                .thenReturn(List.of());

        store.findNearest(new float[] {0.5f, -1f, 0.25f}, 7);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).query(sql.capture(), any(RowMapper.class),
                eq("[0.5,-1.0,0.25]"), eq("[0.5,-1.0,0.25]"), eq(7));
        String issued = sql.getValue();
        assertTrue(issued.contains("embedding <=> ?::vector"), "must rank by cosine distance");
        assertTrue(issued.contains("IS NOT NULL"), "must skip chunks without embeddings");
        assertTrue(issued.contains("ORDER BY c.embedding <=> ?::vector"), "nearest first");
        assertTrue(issued.contains("LIMIT ?"), "limit must be a bound parameter");
        assertTrue(issued.contains("JOIN documents"), "hits carry document titles");
    }

    @Test
    @SuppressWarnings("unchecked")
    void rowMapperBuildsSearchHitFromColumns() throws Exception {
        when(jdbc.query(anyString(), any(RowMapper.class), any(), any(), any()))
                .thenReturn(List.of());
        store.findNearest(new float[] {1f}, 1);

        ArgumentCaptor<RowMapper<SearchHit>> mapper = ArgumentCaptor.forClass(RowMapper.class);
        verify(jdbc).query(anyString(), mapper.capture(), any(), any(), any());

        UUID documentId = UUID.randomUUID();
        ResultSet rs = mock(ResultSet.class);
        when(rs.getObject("document_id", UUID.class)).thenReturn(documentId);
        when(rs.getString("title")).thenReturn("Kafka notes");
        when(rs.getInt("chunk_index")).thenReturn(2);
        when(rs.getString("content")).thenReturn("consumer groups track offsets");
        when(rs.getDouble("score")).thenReturn(0.42);

        assertEquals(new SearchHit(documentId, "Kafka notes", 2, "consumer groups track offsets", 0.42),
                mapper.getValue().mapRow(rs, 0));
    }
}
