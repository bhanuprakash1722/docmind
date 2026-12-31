package com.docmind.api;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Removes a document's chunks. Deleting a document has to take them with it: the chunks table
 * declares no foreign key to documents - Hibernate creates and owns that table, so the
 * constraint cannot live in db/init.sql, which runs before the application has ever started -
 * and nothing else would ever delete the rows. A search joins documents, so orphans never
 * appear as hits, but they stay in the table with their embeddings and keywords, and the
 * index counts in /api/stats were taken straight from chunks and included them.
 */
@Repository
public class ChunkDeleteStore {

    private final JdbcTemplate jdbc;

    public ChunkDeleteStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Deletes every chunk of one document, and answers how many rows went. */
    public int deleteByDocumentId(UUID documentId) {
        return jdbc.update("DELETE FROM chunks WHERE document_id = ?", documentId);
    }
}
