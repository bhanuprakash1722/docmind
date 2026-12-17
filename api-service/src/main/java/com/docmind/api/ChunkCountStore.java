package com.docmind.api;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Counts a document's chunks and how many of them are embedded, in one aggregate query.
 * Used to show indexing progress on a single-document read, so a reindex request has
 * something to check afterwards.
 */
@Repository
public class ChunkCountStore {

    private final JdbcTemplate jdbc;

    public ChunkCountStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Chunk and embedded-chunk counts for one document; zeros when it has no chunks. */
    public DocumentIndexing countFor(UUID documentId) {
        return jdbc.queryForObject(
                "SELECT count(*) AS chunks, count(c.embedding) AS embedded "
                        + "FROM chunks c WHERE c.document_id = ?",
                (rs, rowNum) -> new DocumentIndexing(rs.getInt("chunks"), rs.getInt("embedded")),
                documentId);
    }
}
