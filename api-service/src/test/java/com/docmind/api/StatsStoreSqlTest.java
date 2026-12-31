package com.docmind.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.ResultSet;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/** Verifies the one-statement stats query and its mapping without a database. */
class StatsStoreSqlTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final StatsStore store = new StatsStore(jdbc);

    @Test
    @SuppressWarnings("unchecked")
    void readsEveryCountInOneStatement() {
        when(jdbc.queryForObject(anyString(), any(RowMapper.class)))
                .thenReturn(new StatsResponse(3, 12, 10, 9));

        assertEquals(new StatsResponse(3, 12, 10, 9), store.read());

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).queryForObject(sql.capture(), any(RowMapper.class));
        String issued = sql.getValue();
        assertTrue(issued.contains("(SELECT count(*) FROM documents)"), "document total");
        assertTrue(issued.contains("count(c.id) AS chunks"), "chunk total");
        assertTrue(issued.contains("count(c.embedding) AS embedded"), "embedded chunks only");
        assertTrue(issued.contains("cardinality(c.keywords) > 0"),
                "chunks that carry keyword tags");
        assertTrue(issued.contains("FROM chunks c JOIN documents d ON d.id = c.document_id"),
                "a chunk whose document is gone is not in the index, so it is not counted");
    }

    @Test
    @SuppressWarnings("unchecked")
    void mapsTheFourCounts() throws Exception {
        when(jdbc.queryForObject(anyString(), any(RowMapper.class)))
                .thenReturn(new StatsResponse(0, 0, 0, 0));
        store.read();

        ArgumentCaptor<RowMapper<StatsResponse>> mapper = ArgumentCaptor.forClass(RowMapper.class);
        verify(jdbc).queryForObject(anyString(), mapper.capture());

        ResultSet rs = mock(ResultSet.class);
        when(rs.getInt("documents")).thenReturn(2);
        when(rs.getInt("chunks")).thenReturn(7);
        when(rs.getInt("embedded")).thenReturn(6);
        when(rs.getInt("tagged")).thenReturn(5);

        assertEquals(new StatsResponse(2, 7, 6, 5), mapper.getValue().mapRow(rs, 0));
    }
}
