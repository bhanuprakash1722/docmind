package com.docmind.api;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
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
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/**
 * Verifies the search SQL contract without a database: the pgvector cosine operator and
 * its parameters, the exclusion of un-embedded chunks, the optional title/tag filters,
 * pagination binding, and the row mapping. Actual ranking and filtering are covered
 * against real pgvector by {@code SearchRankingIT}.
 */
class SearchStoreSqlTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final SearchStore store = new SearchStore(jdbc);

    @Test
    @SuppressWarnings("unchecked")
    void findNearestWithoutFiltersIssuesCosineTopKQueryWithPagination() {
        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.of());

        store.findNearest(new float[] {0.5f, -1f, 0.25f}, 7, 0, null, List.of(), List.of());

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).query(sql.capture(), any(RowMapper.class),
                eq("[0.5,-1.0,0.25]"), eq("[0.5,-1.0,0.25]"), eq(7), eq(0));
        String issued = sql.getValue();
        assertTrue(issued.contains("embedding <=> ?::vector"), "must rank by cosine distance");
        assertTrue(issued.contains("IS NOT NULL"), "must skip chunks without embeddings");
        assertTrue(issued.contains("ORDER BY c.embedding <=> ?::vector"), "nearest first");
        assertTrue(issued.contains("LIMIT ? OFFSET ?"), "limit and offset must be bound parameters");
        assertTrue(issued.contains("JOIN documents"), "hits carry document titles");
        assertTrue(issued.contains("c.keywords"), "hits carry the chunk's keyword tags");
        assertFalse(issued.contains("LIKE"), "no title filter without a titleContains value");
        assertFalse(issued.contains("EXISTS (SELECT 1 FROM document_tags"),
                "no tag filter without tags");
        assertTrue(issued.contains("AS tags"), "hits carry the document's own tags");
    }

    @Test
    @SuppressWarnings("unchecked")
    void titleFilterAddsEscapedCaseInsensitiveLike() {
        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.of());

        store.findNearest(new float[] {1f}, 5, 0, "kafka", List.of(), List.of());

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).query(sql.capture(), any(RowMapper.class),
                eq("[1.0]"), eq("%kafka%"), eq("[1.0]"), eq(5), eq(0));
        String issued = sql.getValue();
        assertTrue(issued.contains("LOWER(d.title) LIKE ?"), "title filter must be case-insensitive");
        assertTrue(issued.contains("ESCAPE '\\'"), "wildcards in the filter must be escapable");
    }

    @Test
    @SuppressWarnings("unchecked")
    void tagFilterMatchesDocumentsCarryingAnyListedTag() {
        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.of());

        store.findNearest(new float[] {1f}, 5, 0, null, List.of("kafka", "ai"), List.of());

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).query(sql.capture(), any(RowMapper.class),
                eq("[1.0]"), eq("kafka"), eq("ai"), eq("[1.0]"), eq(5), eq(0));
        String issued = sql.getValue();
        assertTrue(issued.contains("EXISTS (SELECT 1 FROM document_tags t WHERE t.document_id = d.id"),
                "tags live one row per document_tags entry");
        assertTrue(issued.contains("t.tag IN (?, ?)"), "one bound parameter per tag, OR semantics");
    }

    @Test
    @SuppressWarnings("unchecked")
    void combinedFiltersAndOffsetBindInOrder() {
        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.of());

        store.findNearest(new float[] {1f}, 10, 40, "notes", List.of("ai"), List.of());

        verify(jdbc).query(anyString(), any(RowMapper.class),
                eq("[1.0]"), eq("%notes%"), eq("ai"), eq("[1.0]"), eq(10), eq(40));
    }

    @Test
    @SuppressWarnings("unchecked")
    void rowMapperBuildsSearchHitFromColumns() throws Exception {
        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.of());
        store.findNearest(new float[] {1f}, 1, 0, null, List.of(), List.of());

        ArgumentCaptor<RowMapper<SearchHit>> mapper = ArgumentCaptor.forClass(RowMapper.class);
        verify(jdbc).query(anyString(), mapper.capture(), any(Object[].class));

        UUID documentId = UUID.randomUUID();
        ResultSet rs = mock(ResultSet.class);
        when(rs.getObject("document_id", UUID.class)).thenReturn(documentId);
        when(rs.getString("title")).thenReturn("Kafka notes");
        when(rs.getInt("chunk_index")).thenReturn(2);
        when(rs.getString("content")).thenReturn("consumer groups track offsets");
        when(rs.getDouble("score")).thenReturn(0.42);
        java.sql.Array keywords = mock(java.sql.Array.class);
        when(keywords.getArray()).thenReturn(new String[] {"consumers", "offsets"});
        when(rs.getArray("keywords")).thenReturn(keywords);

        assertEquals(new SearchHit(documentId, "Kafka notes", 2, "consumer groups track offsets",
                        List.of("consumers", "offsets"), 0.42, 0.42, 0.0),
                mapper.getValue().mapRow(rs, 0));
    }

    @Test
    @SuppressWarnings("unchecked")
    void rowMapperTreatsAMissingKeywordsArrayAsEmpty() throws Exception {
        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.of());
        store.findNearest(new float[] {1f}, 1, 0, null, List.of(), List.of());

        ArgumentCaptor<RowMapper<SearchHit>> mapper = ArgumentCaptor.forClass(RowMapper.class);
        verify(jdbc).query(anyString(), mapper.capture(), any(Object[].class));

        UUID documentId = UUID.randomUUID();
        ResultSet rs = mock(ResultSet.class);
        when(rs.getObject("document_id", UUID.class)).thenReturn(documentId);
        when(rs.getString("title")).thenReturn("Unindexed");
        when(rs.getInt("chunk_index")).thenReturn(0);
        when(rs.getString("content")).thenReturn("text");
        when(rs.getDouble("score")).thenReturn(0.1);

        assertEquals(List.of(), mapper.getValue().mapRow(rs, 0).keywords());
    }

    @Test
    @SuppressWarnings("unchecked")
    void keywordFilterUsesArrayOverlapOnTheChunk() {
        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.of());

        store.findNearest(new float[] {1f}, 5, 0, null, List.of(), List.of("kafka", "events"));

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).query(sql.capture(), any(RowMapper.class),
                eq("[1.0]"), eq("{\"kafka\",\"events\"}"), eq("[1.0]"), eq(5), eq(0));
        String issued = sql.getValue();
        assertTrue(issued.contains("c.keywords && ?::text[]"),
                "a chunk qualifies when it carries at least one listed keyword");
    }

    @Test
    void arrayLiteralQuotesElementsAndEscapesQuotesAndBackslashes() {
        assertEquals("{\"kafka\",\"event log\"}", SearchStore.toArrayLiteral(List.of("kafka", "event log")));
        assertEquals("{\"a\\\"b\"}", SearchStore.toArrayLiteral(List.of("a\"b")));
        assertEquals("{\"back\\\\slash\"}", SearchStore.toArrayLiteral(List.of("back\\slash")));
        assertEquals("{}", SearchStore.toArrayLiteral(List.of()));
    }

    @Test
    @SuppressWarnings("unchecked")
    void findEmbeddingReadsTheStoredVectorAsText() {
        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.of("[0.5,-1.0]"));

        UUID documentId = UUID.randomUUID();
        Optional<float[]> vector = store.findEmbedding(documentId, 3);

        assertArrayEquals(new float[] {0.5f, -1f}, vector.orElseThrow(), 1e-6f);
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).query(sql.capture(), any(RowMapper.class), eq(documentId), eq(3));
        assertTrue(sql.getValue().contains("embedding::text"), "the vector comes back as text");
        assertTrue(sql.getValue().contains("IS NOT NULL"), "an unembedded chunk has no vector");
    }

    @Test
    @SuppressWarnings("unchecked")
    void findEmbeddingIsEmptyWhenTheChunkIsMissing() {
        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.of());

        assertTrue(store.findEmbedding(UUID.randomUUID(), 0).isEmpty());
    }

    @Test
    @SuppressWarnings("unchecked")
    void findNearestExcludingLeavesTheAnchorChunkOut() {
        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.of());

        UUID documentId = UUID.randomUUID();
        store.findNearestExcluding(new float[] {1f}, documentId, 2, 4);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).query(sql.capture(), any(RowMapper.class),
                eq("[1.0]"), eq(documentId), eq(2), eq("[1.0]"), eq(4));
        String issued = sql.getValue();
        assertTrue(issued.contains("NOT (c.document_id = ? AND c.chunk_index = ?)"),
                "a chunk must not be its own neighbour");
        assertTrue(issued.contains("ORDER BY c.embedding <=> ?::vector LIMIT ?"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void keywordQueryMatchesAnyTermThroughTheStoredFullTextColumn() {
        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.of());

        store.findByKeywords(List.of("kafka", "events"), 20, "notes", List.of("ai"),
                List.of("kafka"));

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).query(sql.capture(), any(RowMapper.class),
                eq("kafka"), eq("events"), eq("%notes%"), eq("ai"), eq("{\"kafka\"}"), eq(20));
        String issued = sql.getValue();
        assertTrue(issued.contains("c.content_tsv @@ plainto_tsquery('english', ?)"),
                "the stored tsvector column answers the match, backed by its GIN index");
        assertTrue(issued.contains(" OR "), "a chunk qualifies when it holds any one term");
        assertFalse(issued.contains("c.embedding IS NOT NULL"),
                "keyword search must also find chunks that are not embedded yet");
        assertFalse(issued.contains("ORDER BY c."), "ranking happens in Java, not in SQL");
        assertTrue(issued.contains("AS tags"), "keyword hits carry the document's tags too");
        assertTrue(issued.contains("LIMIT ?"), "the window is bounded");
    }

    @Test
    @SuppressWarnings("unchecked")
    void keywordQueryWithoutTermsReadsNothing() {
        assertEquals(List.of(), store.findByKeywords(List.of(), 20, null, List.of(), List.of()));
        verify(jdbc, org.mockito.Mockito.never()).query(anyString(), any(RowMapper.class),
                any(Object[].class));
    }
}
