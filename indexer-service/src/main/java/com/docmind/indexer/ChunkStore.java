package com.docmind.indexer;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Stores document chunks in PostgreSQL (pgvector database). Inserts are idempotent on
 * the natural key (document_id, chunk_index): re-saving a document's chunks updates
 * content in place instead of duplicating rows. Embeddings are written later by the
 * indexing pipeline.
 */
@Repository
public class ChunkStore {

    private final JdbcTemplate jdbc;

    public ChunkStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Inserts a document's chunks, but only while the document still exists: the insert carries
     * its own {@code WHERE EXISTS} against {@code documents}, so a delete that lands between the
     * check in {@link IndexingService} and this write cannot put chunks back for a document that
     * is gone. Checking here rather than in Java is what makes it a single statement with no
     * window between the question and the answer.
     */
    public void saveAll(List<ChunkRecord> chunks) {
        if (chunks.isEmpty()) {
            return;
        }
        jdbc.batchUpdate(
                "INSERT INTO chunks (id, document_id, chunk_index, content) "
                        + "SELECT ?, ?, ?, ? WHERE EXISTS "
                        + "(SELECT 1 FROM documents d WHERE d.id = ?) "
                        + "ON CONFLICT (document_id, chunk_index) DO UPDATE SET content = EXCLUDED.content",
                chunks,
                chunks.size(),
                (ps, chunk) -> {
                    ps.setObject(1, chunk.id());
                    ps.setObject(2, chunk.documentId());
                    ps.setInt(3, chunk.chunkIndex());
                    ps.setString(4, chunk.content());
                    ps.setObject(5, chunk.documentId());
                });
    }

    /**
     * Whether a document still exists. The api-service owns the documents table - Hibernate
     * creates it - but both services share one schema, and this service writes rows keyed by a
     * document id, so it has to be able to ask whether that document is still there before
     * spending an embedding pass on it.
     */
    public boolean documentExists(UUID documentId) {
        Boolean exists = jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM documents d WHERE d.id = ?)", Boolean.class,
                documentId);
        return Boolean.TRUE.equals(exists);
    }

    /** Writes vectors for already-saved chunks (same order and size as {@code chunks}). */
    public void saveEmbeddings(List<ChunkRecord> chunks, List<float[]> vectors) {
        if (chunks.size() != vectors.size()) {
            throw new IllegalArgumentException(
                    "chunks and vectors differ in size: " + chunks.size() + " vs " + vectors.size());
        }
        if (chunks.isEmpty()) {
            return;
        }
        jdbc.batchUpdate(
                "UPDATE chunks SET embedding = ?::vector WHERE document_id = ? AND chunk_index = ?",
                java.util.stream.IntStream.range(0, chunks.size()).boxed().toList(),
                chunks.size(),
                (ps, i) -> {
                    ps.setString(1, toVectorLiteral(vectors.get(i)));
                    ps.setObject(2, chunks.get(i).documentId());
                    ps.setInt(3, chunks.get(i).chunkIndex());
                });
    }

    /**
     * Writes extractive keywords for already-saved chunks (same order and size as
     * {@code chunks}). Keywords are ASCII alphanumeric (see KeywordExtractor), so the
     * Postgres array literal needs no quoting.
     */
    public void saveKeywords(List<ChunkRecord> chunks, List<List<String>> keywords) {
        if (chunks.size() != keywords.size()) {
            throw new IllegalArgumentException(
                    "chunks and keywords differ in size: " + chunks.size() + " vs " + keywords.size());
        }
        if (chunks.isEmpty()) {
            return;
        }
        jdbc.batchUpdate(
                "UPDATE chunks SET keywords = ?::text[] WHERE document_id = ? AND chunk_index = ?",
                java.util.stream.IntStream.range(0, chunks.size()).boxed().toList(),
                chunks.size(),
                (ps, i) -> {
                    ps.setString(1, toArrayLiteral(keywords.get(i)));
                    ps.setObject(2, chunks.get(i).documentId());
                    ps.setInt(3, chunks.get(i).chunkIndex());
                });
    }

    /** Postgres text-array literal, e.g. {kafka,offsets}; empty list gives {}. */
    static String toArrayLiteral(List<String> values) {
        return "{" + String.join(",", values) + "}";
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

    public List<ChunkRecord> findByDocumentId(UUID documentId) {
        return jdbc.query(
                "SELECT id, document_id, chunk_index, content FROM chunks "
                        + "WHERE document_id = ? ORDER BY chunk_index",
                (rs, rowNum) -> new ChunkRecord(
                        rs.getObject("id", UUID.class),
                        rs.getObject("document_id", UUID.class),
                        rs.getInt("chunk_index"),
                        rs.getString("content")),
                documentId);
    }

    public int deleteByDocumentId(UUID documentId) {
        return jdbc.update("DELETE FROM chunks WHERE document_id = ?", documentId);
    }
}
