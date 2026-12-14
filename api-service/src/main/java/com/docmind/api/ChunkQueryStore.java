package com.docmind.api;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/**
 * Reads a document's chunks in order for the chunk listing. Search has its own query in
 * {@link SearchStore}; this one exists so a caller can see what a document was split into
 * and which chunk to feed to the "more like this" endpoint, without ranking anything.
 */
@Repository
public class ChunkQueryStore {

    private static final RowMapper<ChunkSummary> SUMMARY_MAPPER = (rs, rowNum) -> {
        String content = rs.getString("content");
        return new ChunkSummary(
                rs.getInt("chunk_index"),
                ChunkSummary.previewOf(content),
                content == null ? 0 : content.length(),
                keywords(rs),
                rs.getBoolean("indexed"));
    };

    private final JdbcTemplate jdbc;

    public ChunkQueryStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The document's chunks in chunk order; empty when the document was never indexed. */
    public List<ChunkSummary> findByDocumentId(UUID documentId) {
        return jdbc.query(
                "SELECT c.chunk_index, c.content, c.keywords, (c.embedding IS NOT NULL) AS indexed "
                        + "FROM chunks c WHERE c.document_id = ? ORDER BY c.chunk_index",
                SUMMARY_MAPPER,
                documentId);
    }

    /** The chunk's keyword tags as a list; a missing or null array reads as empty. */
    private static List<String> keywords(java.sql.ResultSet rs) throws java.sql.SQLException {
        java.sql.Array array = rs.getArray("keywords");
        if (array == null) {
            return List.of();
        }
        String[] values = (String[]) array.getArray();
        return values == null ? List.of() : List.of(values);
    }
}
