package com.docmind.api;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Reads the index counts in one statement: the document total comes from a scalar subquery
 * and the chunk totals from aggregates over {@code chunks}, so an empty table still answers
 * a row of zeros.
 *
 * <p>The chunk aggregates join {@code documents}: a chunk whose document no longer exists is
 * not in the index, and counting it would report storage that search can never reach.
 */
@Repository
public class StatsStore {

    private final JdbcTemplate jdbc;

    public StatsStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public StatsResponse read() {
        return jdbc.queryForObject(
                "SELECT (SELECT count(*) FROM documents) AS documents, "
                        + "count(c.id) AS chunks, "
                        + "count(c.embedding) AS embedded, "
                        + "count(*) FILTER (WHERE cardinality(c.keywords) > 0) AS tagged "
                        + "FROM chunks c JOIN documents d ON d.id = c.document_id",
                (rs, rowNum) -> new StatsResponse(
                        rs.getInt("documents"),
                        rs.getInt("chunks"),
                        rs.getInt("embedded"),
                        rs.getInt("tagged")));
    }
}
