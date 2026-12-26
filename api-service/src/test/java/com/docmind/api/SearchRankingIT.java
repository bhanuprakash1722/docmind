package com.docmind.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * Ranking tests against a real PostgreSQL + pgvector, with fixture vectors whose cosine
 * geometry is known exactly. Skipped by {@code mvn verify} (surefire only runs *Test);
 * run on demand with:
 *
 * <pre>mvn -pl api-service -Dtest=SearchRankingIT test</pre>
 *
 * Expects PostgreSQL at jdbc:postgresql://localhost:5432/docmind (override with
 * -Ddocmind.it.jdbc.url=..., docmind.it.jdbc.user, docmind.it.jdbc.password) and skips
 * itself when the database is not reachable. The test runs in its own database,
 * {@code docmind_it}, created on demand, so leftover development data cannot interfere;
 * fixture rows are deleted afterwards.
 */
class SearchRankingIT {

    private static final String URL =
            System.getProperty("docmind.it.jdbc.url", "jdbc:postgresql://localhost:5432/docmind");
    private static final String USER = System.getProperty("docmind.it.jdbc.user", "docmind");
    private static final String PASSWORD = System.getProperty("docmind.it.jdbc.password", "docmind");

    private static final UUID DOC_NEAR = UUID.fromString("00000000-0000-4000-8000-0000000000a1");
    private static final UUID DOC_MID = UUID.fromString("00000000-0000-4000-8000-0000000000b2");
    private static final UUID DOC_FAR = UUID.fromString("00000000-0000-4000-8000-0000000000c3");

    private static JdbcTemplate jdbc;
    private static SearchStore store;

    /** Query vector: unit vector along dimension 0. */
    private static float[] query() {
        float[] v = new float[384];
        v[0] = 1f;
        return v;
    }

    /** unit * e[dim], a unit vector with the given leading components. */
    private static float[] vector(float c0, float c1) {
        float[] v = new float[384];
        v[0] = c0;
        v[1] = c1;
        return v;
    }

    @BeforeAll
    static void setUp() {
        assumeTrue(postgresReachable(), "PostgreSQL not reachable at " + URL + " - skipping");
        JdbcTemplate admin = new JdbcTemplate(new DriverManagerDataSource(URL, USER, PASSWORD));
        if (Boolean.FALSE.equals(admin.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM pg_database WHERE datname = 'docmind_it')",
                Boolean.class))) {
            admin.execute("CREATE DATABASE docmind_it");
        }
        String itUrl = URL.substring(0, URL.lastIndexOf('/') + 1) + "docmind_it";
        jdbc = new JdbcTemplate(new DriverManagerDataSource(itUrl, USER, PASSWORD));
        store = new SearchStore(jdbc);

        jdbc.execute("CREATE EXTENSION IF NOT EXISTS vector");
        jdbc.execute("CREATE TABLE IF NOT EXISTS documents ("
                + "id UUID PRIMARY KEY, title VARCHAR(200) NOT NULL, "
                + "body TEXT NOT NULL, created_at TIMESTAMPTZ NOT NULL DEFAULT now())");
        jdbc.execute("CREATE TABLE IF NOT EXISTS chunks ("
                + "id UUID PRIMARY KEY, document_id UUID NOT NULL, chunk_index INTEGER NOT NULL, "
                + "content TEXT NOT NULL, embedding vector(384), "
                + "created_at TIMESTAMPTZ NOT NULL DEFAULT now(), "
                + "UNIQUE (document_id, chunk_index))");
        jdbc.execute("CREATE TABLE IF NOT EXISTS document_tags ("
                + "document_id UUID NOT NULL, tag VARCHAR(50) NOT NULL)");
        // Same upgrade path as db/init.sql: databases created before Day 17 gain the column.
        jdbc.execute("ALTER TABLE chunks ADD COLUMN IF NOT EXISTS keywords TEXT[] NOT NULL DEFAULT '{}'");
        jdbc.execute("CREATE INDEX IF NOT EXISTS chunks_keywords_gin ON chunks USING GIN (keywords)");

        insertDocument(DOC_NEAR, "Near doc");
        insertDocument(DOC_MID, "Mid doc");
        insertDocument(DOC_FAR, "Far doc");
        // Cosine with the query (e0): 1.0, 0.8, 0.0 - known before any database exists.
        insertChunk(DOC_NEAR, 0, "identical direction", vector(1f, 0f));
        insertChunk(DOC_MID, 0, "mostly aligned", vector(0.8f, 0.6f));
        insertChunk(DOC_FAR, 0, "orthogonal", vector(0f, 1f));
        // Same document, second chunk, orthogonal: tests ordering across chunk_index.
        insertChunk(DOC_NEAR, 1, "orthogonal second chunk", vector(0f, 1f));
        // Never embedded: must be excluded from results entirely.
        jdbc.update("INSERT INTO chunks (id, document_id, chunk_index, content) VALUES (?, ?, ?, ?)",
                UUID.randomUUID(), DOC_FAR, 1, "not yet indexed");
        // Tags as the application stores them: one lowercase row per tag.
        jdbc.update("DELETE FROM document_tags WHERE document_id IN (?, ?, ?)", DOC_NEAR, DOC_MID, DOC_FAR);
        insertTag(DOC_NEAR, "kafka");
        insertTag(DOC_NEAR, "ai");
        insertTag(DOC_MID, "ai");
        // Keyword tags as the indexer stores them (Day 17); hybrid reranking reads them.
        jdbc.update("UPDATE chunks SET keywords = ?::text[] WHERE document_id = ? AND chunk_index = 0",
                "{orthogonal}", DOC_FAR);
        jdbc.update("UPDATE chunks SET keywords = ?::text[] WHERE document_id = ? AND chunk_index = 1",
                "{second}", DOC_NEAR);
        jdbc.update("UPDATE chunks SET keywords = ?::text[] WHERE document_id = ? AND chunk_index = 0",
                "{aligned}", DOC_MID);
    }

    @AfterAll
    static void tearDown() {
        if (jdbc != null) {
            jdbc.update("DELETE FROM chunks WHERE document_id IN (?, ?, ?)", DOC_NEAR, DOC_MID, DOC_FAR);
            jdbc.update("DELETE FROM document_tags WHERE document_id IN (?, ?, ?)", DOC_NEAR, DOC_MID, DOC_FAR);
            jdbc.update("DELETE FROM documents WHERE id IN (?, ?, ?)", DOC_NEAR, DOC_MID, DOC_FAR);
        }
    }

    @Test
    void ranksByCosineSimilarityWithKnownFixtures() {
        List<SearchHit> hits = store.findNearest(query(), 10, 0, null, List.of(), List.of());

        assertEquals(4, hits.size(), "the un-embedded chunk must not appear");
        assertEquals(new SearchHit(DOC_NEAR, "Near doc", 0, "identical direction", hits.get(0).score()),
                hits.get(0));
        assertEquals(DOC_MID, hits.get(1).documentId());
        // The two orthogonal chunks tie at score 0.0; either order is correct.
        assertEquals(Set.of("orthogonal", "orthogonal second chunk"),
                Set.of(hits.get(2).content(), hits.get(3).content()));

        assertEquals(1.0, hits.get(0).score(), 1e-4, "identical vector scores ~1.0");
        assertEquals(0.8, hits.get(1).score(), 1e-4, "0.8*e0 + 0.6*e1 has cosine 0.8 with e0");
        assertEquals(0.0, hits.get(2).score(), 1e-4, "orthogonal vectors score ~0.0");
        assertEquals(0.0, hits.get(3).score(), 1e-4, "orthogonal vectors score ~0.0");
        assertTrue(hits.get(0).score() > hits.get(1).score()
                && hits.get(1).score() > hits.get(2).score(), "strictly decreasing scores");
    }

    @Test
    void limitKeepsOnlyTheNearest() {
        List<SearchHit> hits = store.findNearest(query(), 2, 0, null, List.of(), List.of());

        assertEquals(2, hits.size());
        assertEquals(DOC_NEAR, hits.get(0).documentId());
        assertEquals(DOC_MID, hits.get(1).documentId());
    }

    @Test
    void titleFilterNarrowsToMatchingDocuments() {
        List<SearchHit> hits = store.findNearest(query(), 10, 0, "near", List.of(), List.of());

        assertEquals(2, hits.size(), "only the two chunks of 'Near doc' qualify");
        assertTrue(hits.stream().allMatch(hit -> hit.documentId().equals(DOC_NEAR)));
        assertTrue(hits.stream().allMatch(hit -> hit.title().equals("Near doc")));
    }

    @Test
    void tagFilterMatchesDocumentsCarryingAnyListedTag() {
        List<SearchHit> hits = store.findNearest(query(), 10, 0, null, List.of("kafka", "nonexistent"), List.of());

        assertEquals(2, hits.size(), "only DOC_NEAR carries the kafka tag");
        assertTrue(hits.stream().allMatch(hit -> hit.documentId().equals(DOC_NEAR)));
    }

    @Test
    void tagFilterWithSharedTagSpansDocuments() {
        List<SearchHit> hits = store.findNearest(query(), 10, 0, null, List.of("ai"), List.of());

        assertEquals(3, hits.size(), "DOC_NEAR (2 chunks) and DOC_MID (1 chunk) carry the ai tag");
        assertTrue(hits.stream().allMatch(
                hit -> hit.documentId().equals(DOC_NEAR) || hit.documentId().equals(DOC_MID)));
    }

    @Test
    void offsetPagesThroughTheRanking() {
        List<SearchHit> page = store.findNearest(query(), 2, 1, null, List.of(), List.of());

        assertEquals(2, page.size());
        assertEquals(DOC_MID, page.get(0).documentId(), "offset 1 skips the nearest hit");
        assertTrue(Set.of("orthogonal", "orthogonal second chunk").contains(page.get(1).content()));

        assertTrue(store.findNearest(query(), 10, 100, null, List.of(), List.of()).isEmpty(),
                "an offset past the end returns nothing");
    }

    @Test
    void keywordFilterNarrowsToTheChunkNotTheDocument() {
        List<SearchHit> hits = store.findNearest(query(), 10, 0, null, List.of(),
                List.of("second"));

        assertEquals(1, hits.size());
        assertEquals(DOC_NEAR, hits.get(0).documentId());
        assertEquals(1, hits.get(0).chunkIndex(),
                "the document's other chunk carries no such keyword and is filtered out");
        assertEquals(List.of("second"), hits.get(0).keywords());
    }

    @Test
    void keywordFilterMatchesAnyListedKeyword() {
        List<SearchHit> hits = store.findNearest(query(), 10, 0, null, List.of(),
                List.of("second", "aligned"));

        assertEquals(2, hits.size(), "overlap semantics: any listed keyword qualifies");
    }

    @Test
    void keywordFilterWithNoMatchingKeywordReturnsNothing() {
        assertTrue(store.findNearest(query(), 10, 0, null, List.of(),
                List.of("nonexistent")).isEmpty());
    }

    @Test
    void hybridRerankingLiftsTheLexicalMatchesAboveTheCloserVector() {
        SearchService service = new SearchService(fixedQueryEmbedder(), store);
        // Query terms after stopword removal: [orthogonal], which two chunks use word for word.
        String query = "orthogonal";

        List<SearchHit> semantic = service.search(new SearchRequest(query, 10)).hits();
        assertEquals(DOC_MID, semantic.get(1).documentId(),
                "vector order alone puts the 0.8 cosine chunk second");

        List<SearchHit> hybrid = service.search(
                new SearchRequest(query, 10, null, null, null, true)).hits();

        assertEquals(4, hybrid.size(), "the candidate window covers every embedded chunk");
        assertEquals(DOC_NEAR, hybrid.get(0).documentId(), "the exact vector match still leads");
        assertEquals(DOC_MID, hybrid.get(3).documentId(),
                "the chunk with no lexical overlap drops to last despite the better vector");
        assertEquals(0.5, hybrid.get(0).score(), 1e-4, "0.5 * 1.0 cosine + 0.5 * 0.0 lexical");
        assertEquals(0.4, hybrid.get(3).score(), 1e-4, "0.5 * 0.8 cosine + 0.5 * 0.0 lexical");
        assertTrue(hybrid.stream().anyMatch(hit -> hit.lexicalScore() == 1.0),
                "the chunks using the query word score 1.0 on the lexical half");
        assertEquals(List.of("orthogonal"), hybrid.stream()
                .filter(hit -> hit.documentId().equals(DOC_FAR))
                .findFirst().orElseThrow().keywords(),
                "hits carry the keyword tags the indexer stored");
    }

    /** Returns the fixture query vector for any text, so hybrid scores are exact. */
    private static Embedder fixedQueryEmbedder() {
        return new Embedder() {
            @Override
            public int dimensions() {
                return 384;
            }

            @Override
            public float[] embed(String text) {
                return query();
            }
        };
    }

    private static void insertDocument(UUID id, String title) {
        jdbc.update("INSERT INTO documents (id, title, body) VALUES (?, ?, ?) "
                + "ON CONFLICT (id) DO NOTHING", id, title, "fixture body");
    }

    private static void insertChunk(UUID documentId, int chunkIndex, String content, float[] vector) {
        jdbc.update("INSERT INTO chunks (id, document_id, chunk_index, content, embedding) "
                        + "VALUES (?, ?, ?, ?, ?::vector) "
                        + "ON CONFLICT (document_id, chunk_index) DO UPDATE SET embedding = EXCLUDED.embedding",
                UUID.randomUUID(), documentId, chunkIndex, content, SearchStore.toVectorLiteral(vector));
    }

    private static void insertTag(UUID documentId, String tag) {
        jdbc.update("INSERT INTO document_tags (document_id, tag) VALUES (?, ?)", documentId, tag);
    }

    private static boolean postgresReachable() {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("localhost", 5432), 500);
            return true;
        } catch (IOException e) {
            return false;
        }
    }
}
