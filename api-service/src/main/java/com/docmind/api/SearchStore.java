package com.docmind.api;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Runs the semantic search query against pgvector: cosine distance ({@code <=>}) over
 * stored chunk embeddings, joined back to documents for titles. Chunks without an
 * embedding yet (created, not yet indexed) are excluded rather than ranked.
 */
@Repository
public class SearchStore {

    private final JdbcTemplate jdbc;

    public SearchStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<SearchHit> findNearest(float[] queryVector, int limit) {
        String literal = toVectorLiteral(queryVector);
        return jdbc.query(
                "SELECT c.document_id, d.title, c.chunk_index, c.content, "
                        + "1 - (c.embedding <=> ?::vector) AS score "
                        + "FROM chunks c JOIN documents d ON d.id = c.document_id "
                        + "WHERE c.embedding IS NOT NULL "
                        + "ORDER BY c.embedding <=> ?::vector "
                        + "LIMIT ?",
                (rs, rowNum) -> new SearchHit(
                        rs.getObject("document_id", UUID.class),
                        rs.getString("title"),
                        rs.getInt("chunk_index"),
                        rs.getString("content"),
                        rs.getDouble("score")),
                literal, literal, limit);
    }

    /** pgvector text format, e.g. [0.1,0.2,0.3]. */
    static String toVectorLiteral(float[] vector) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(vector[i]);
        }
        return sb.append(']').toString();
    }
}
