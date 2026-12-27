package com.docmind.api;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/**
 * Runs the semantic search query against pgvector: cosine distance ({@code <=>}) over
 * stored chunk embeddings, joined back to documents for titles. Chunks without an
 * embedding yet (created, not yet indexed) are excluded rather than ranked.
 *
 * <p>Optional filters narrow the candidate set before ranking: a case-insensitive
 * substring match on the document title (LIKE wildcards in the filter are escaped so
 * they match literally), and a tag match - a document qualifies when it carries at
 * least one of the given tags, one lowercase row per tag in document_tags.
 * {@code limit}/{@code offset} page through the ranking. Each hit carries the chunk's
 * stored keyword tags next to its content; the score here is cosine similarity, and
 * hybrid reranking happens in {@link SearchService}.
 */
@Repository
public class SearchStore {

    private static final RowMapper<SearchHit> HIT_MAPPER = (rs, rowNum) -> {
        double score = rs.getDouble("score");
        return new SearchHit(
                rs.getObject("document_id", UUID.class),
                rs.getString("title"),
                rs.getInt("chunk_index"),
                rs.getString("content"),
                keywords(rs),
                tags(rs),
                score,
                score,
                0.0,
                null,
                null);
    };

    private final JdbcTemplate jdbc;

    public SearchStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * {@code titleContains}, {@code tags} and {@code keywords} must already be normalized
     * by the caller (trimmed, lowercased); null/empty means no filter. Tags narrow the
     * document, keywords narrow the chunk.
     */
    public List<SearchHit> findNearest(float[] queryVector, int limit, int offset,
            String titleContains, List<String> tags, List<String> keywords) {
        String literal = toVectorLiteral(queryVector);
        StringBuilder sql = new StringBuilder(
                "SELECT c.document_id, d.title, c.chunk_index, c.content, c.keywords, "
                        + DOCUMENT_TAGS + ", "
                        + "1 - (c.embedding <=> ?::vector) AS score "
                        + "FROM chunks c JOIN documents d ON d.id = c.document_id "
                        + "WHERE c.embedding IS NOT NULL ");
        List<Object> params = new ArrayList<>();
        params.add(literal);
        if (titleContains != null) {
            sql.append("AND LOWER(d.title) LIKE ? ESCAPE '\\' ");
            params.add("%" + escapeLike(titleContains) + "%");
        }
        if (tags != null && !tags.isEmpty()) {
            sql.append("AND EXISTS (SELECT 1 FROM document_tags t "
                            + "WHERE t.document_id = d.id AND t.tag IN (")
                    .append(String.join(", ", Collections.nCopies(tags.size(), "?")))
                    .append(")) ");
            params.addAll(tags);
        }
        if (keywords != null && !keywords.isEmpty()) {
            // Array overlap: the chunk qualifies when it carries at least one keyword.
            sql.append("AND c.keywords && ?::text[] ");
            params.add(toArrayLiteral(keywords));
        }
        sql.append("ORDER BY c.embedding <=> ?::vector LIMIT ? OFFSET ?");
        params.add(literal);
        params.add(limit);
        params.add(offset);
        return jdbc.query(sql.toString(), HIT_MAPPER, params.toArray());
    }

    /**
     * Chunks whose text matches at least one of {@code terms} as a full-text query (the
     * stored {@code content_tsv} column, answered by a GIN index, with English stemming),
     * narrowed by the same title/tag/keyword filters as search. No embedding is required, so
     * a chunk that has not been indexed yet can still be found. Nothing is ranked here: the
     * caller scores the window it gets back, so a chunk that only matched through stemming
     * ends up behind every chunk that holds the query's own words.
     */
    public List<SearchHit> findByKeywords(List<String> terms, int limit, String titleContains,
            List<String> tags, List<String> keywords) {
        if (terms == null || terms.isEmpty()) {
            return List.of();
        }
        StringBuilder sql = new StringBuilder(
                "SELECT c.document_id, d.title, c.chunk_index, c.content, c.keywords, "
                        + DOCUMENT_TAGS + ", "
                        + "0.0 AS score "
                        + "FROM chunks c JOIN documents d ON d.id = c.document_id WHERE (");
        List<Object> params = new ArrayList<>();
        for (int i = 0; i < terms.size(); i++) {
            if (i > 0) {
                sql.append(" OR ");
            }
            sql.append("c.content_tsv @@ plainto_tsquery('english', ?)");
            params.add(terms.get(i));
        }
        sql.append(") ");
        if (titleContains != null) {
            sql.append("AND LOWER(d.title) LIKE ? ESCAPE '\\' ");
            params.add("%" + escapeLike(titleContains) + "%");
        }
        if (tags != null && !tags.isEmpty()) {
            sql.append("AND EXISTS (SELECT 1 FROM document_tags t "
                            + "WHERE t.document_id = d.id AND t.tag IN (")
                    .append(String.join(", ", Collections.nCopies(tags.size(), "?")))
                    .append(")) ");
            params.addAll(tags);
        }
        if (keywords != null && !keywords.isEmpty()) {
            sql.append("AND c.keywords && ?::text[] ");
            params.add(toArrayLiteral(keywords));
        }
        sql.append("LIMIT ?");
        params.add(limit);
        return jdbc.query(sql.toString(), HIT_MAPPER, params.toArray());
    }

    /**
     * The stored embedding of one chunk; empty when the chunk is missing or not embedded
     * yet. The "more like this" lookup uses it as the query vector.
     */
    public Optional<float[]> findEmbedding(UUID documentId, int chunkIndex) {
        List<String> rows = jdbc.query(
                "SELECT c.embedding::text AS embedding FROM chunks c "
                        + "WHERE c.document_id = ? AND c.chunk_index = ? "
                        + "AND c.embedding IS NOT NULL",
                (rs, rowNum) -> rs.getString("embedding"),
                documentId, chunkIndex);
        return rows.isEmpty() ? Optional.empty() : Optional.of(parseVector(rows.get(0)));
    }

    /**
     * Chunks nearest to {@code queryVector}, skipping the anchor chunk itself, so a
     * "more like this" result never contains the chunk it started from.
     */
    public List<SearchHit> findNearestExcluding(float[] queryVector, UUID documentId,
            int chunkIndex, int limit) {
        String literal = toVectorLiteral(queryVector);
        return jdbc.query(
                "SELECT c.document_id, d.title, c.chunk_index, c.content, c.keywords, "
                        + DOCUMENT_TAGS + ", "
                        + "1 - (c.embedding <=> ?::vector) AS score "
                        + "FROM chunks c JOIN documents d ON d.id = c.document_id "
                        + "WHERE c.embedding IS NOT NULL "
                        + "AND NOT (c.document_id = ? AND c.chunk_index = ?) "
                        + "ORDER BY c.embedding <=> ?::vector LIMIT ?",
                HIT_MAPPER, literal, documentId, chunkIndex, literal, limit);
    }

    /** The chunk's keyword tags as a list; a missing or null array reads as empty. */
    /** The document's own tags as a text array, ordered so a response is stable. */
    static final String DOCUMENT_TAGS =
            "COALESCE(ARRAY(SELECT t.tag FROM document_tags t WHERE t.document_id = d.id "
                    + "ORDER BY t.tag), '{}') AS tags";

    /** The document tags of one row: what a tag filter matched on, and what facets count. */
    private static List<String> tags(java.sql.ResultSet rs) throws java.sql.SQLException {
        java.sql.Array array = rs.getArray("tags");
        if (array == null) {
            return List.of();
        }
        String[] values = (String[]) array.getArray();
        return values == null ? List.of() : List.of(values);
    }

    private static List<String> keywords(java.sql.ResultSet rs) throws java.sql.SQLException {
        java.sql.Array array = rs.getArray("keywords");
        if (array == null) {
            return List.of();
        }
        String[] values = (String[]) array.getArray();
        return values == null ? List.of() : List.of(values);
    }

    /**
     * Postgres text-array literal with quoted elements, e.g. {"kafka","event log"}. Values
     * are quoted so a filter with spaces or punctuation cannot break the literal; the
     * column stores plain words, which compare equal to their quoted form.
     */
    static String toArrayLiteral(List<String> values) {
        StringBuilder sb = new StringBuilder("{");
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append('"');
            for (char ch : values.get(i).toCharArray()) {
                if (ch == '"' || ch == '\\') {
                    sb.append('\\');
                }
                sb.append(ch);
            }
            sb.append('"');
        }
        return sb.append('}').toString();
    }

    /** pgvector text format back to floats: "[0.1,0.2]" becomes {0.1f, 0.2f}. */
    static float[] parseVector(String literal) {
        String body = literal.trim();
        if (body.startsWith("[")) {
            body = body.substring(1);
        }
        if (body.endsWith("]")) {
            body = body.substring(0, body.length() - 1);
        }
        if (body.isBlank()) {
            return new float[0];
        }
        String[] parts = body.split(",");
        float[] vector = new float[parts.length];
        for (int i = 0; i < parts.length; i++) {
            vector[i] = Float.parseFloat(parts[i].trim());
        }
        return vector;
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

    /** Escapes LIKE wildcards and the escape character itself (used with ESCAPE '\'). */
    static String escapeLike(String value) {
        StringBuilder sb = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch == '\\' || ch == '%' || ch == '_') {
                sb.append('\\');
            }
            sb.append(ch);
        }
        return sb.toString();
    }
}
