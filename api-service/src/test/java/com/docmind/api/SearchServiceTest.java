package com.docmind.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SearchServiceTest {

    private final Embedder embedder = mock(Embedder.class);
    private final SearchStore store = mock(SearchStore.class);
    private final SearchService service = new SearchService(embedder, store);

    /** The hits of a search, which is what most tests here care about. */
    private List<SearchHit> searchHits(SearchRequest request) {
        return service.search(request).hits();
    }

    @Test
    void embedsTheQueryAndReturnsNearestChunks() {
        float[] vector = new float[384];
        vector[0] = 1f;
        when(embedder.embed("kafka offsets")).thenReturn(vector);
        List<SearchHit> hits = List.of(
                new SearchHit(UUID.randomUUID(), "Kafka notes", 0, "Kafka is...", 0.93));
        when(store.findNearest(vector, 5, 0, null, List.of(), List.of())).thenReturn(hits);

        List<SearchHit> result = searchHits(new SearchRequest("kafka offsets", null));

        assertEquals(hits.get(0).documentId(), result.get(0).documentId());
        assertEquals(0.93, result.get(0).score(), 1e-9);
        verify(embedder).embed("kafka offsets");
        verify(store).findNearest(vector, 5, 0, null, List.of(), List.of());
    }

    @Test
    void defaultsLimitToFiveAndOffsetToZero() {
        when(embedder.embed(eq("q"))).thenReturn(new float[384]);

        searchHits(new SearchRequest("q", null));

        verify(store).findNearest(org.mockito.ArgumentMatchers.any(), eq(5), eq(0),
                org.mockito.ArgumentMatchers.isNull(), eq(List.of()), eq(List.of()));
    }

    @Test
    void passesAnExplicitLimitThrough() {
        float[] vector = new float[384];
        when(embedder.embed("q")).thenReturn(vector);

        searchHits(new SearchRequest("q", 20));

        verify(store).findNearest(vector, 20, 0, null, List.of(), List.of());
    }

    @Test
    void passesNormalizedFiltersAndOffsetThrough() {
        float[] vector = new float[384];
        when(embedder.embed("q")).thenReturn(vector);

        searchHits(new SearchRequest("q", 10, 30, "  Kafka ", List.of(" AI ", "kafka", "ai")));

        verify(store).findNearest(vector, 10, 30, "kafka", List.of("ai", "kafka"), List.of());
    }

    @Test
    void keepsTheStoreRankingWithoutResorting() {
        // The store orders by cosine distance; the service must not re-sort by score.
        float[] vector = new float[384];
        when(embedder.embed("q")).thenReturn(vector);
        List<SearchHit> storeOrder = List.of(
                new SearchHit(UUID.randomUUID(), "best", 0, "a", 0.9),
                new SearchHit(UUID.randomUUID(), "worst", 1, "b", -0.3),
                new SearchHit(UUID.randomUUID(), "middle", 0, "c", 0.5));
        when(store.findNearest(vector, 10, 0, null, List.of(), List.of())).thenReturn(storeOrder);

        assertEquals(storeOrder.stream().map(SearchHit::documentId).toList(),
                searchHits(new SearchRequest("q", 10)).stream()
                        .map(SearchHit::documentId).toList());
    }

    @Test
    void hybridPullsAnOversampledVectorWindowAndReranksByTheBlend() {
        float[] vector = new float[384];
        when(embedder.embed("how do consumers read events")).thenReturn(vector);
        UUID vectorBest = UUID.randomUUID();
        UUID lexicalBest = UUID.randomUUID();
        when(store.findNearest(vector, 8, 0, null, List.of(), List.of())).thenReturn(List.of(
                new SearchHit(vectorBest, "Bread notes", 0, "starter hydration crumb", 0.9),
                new SearchHit(lexicalBest, "Kafka notes", 0, "consumers read events at their pace",
                        0.6)));
        SearchRequest request = new SearchRequest("how do consumers read events", 2, null, null,
                null, true);

        List<SearchHit> hits = searchHits(request);

        assertEquals(2, hits.size());
        assertEquals(lexicalBest, hits.get(0).documentId(),
                "a chunk using the query's own words outranks a closer vector with no overlap");
        assertEquals(0.8, hits.get(0).score(), 1e-9, "0.5 * 0.6 cosine + 0.5 * 1.0 lexical");
        assertEquals(1.0, hits.get(0).lexicalScore(), 1e-9);
        assertEquals(0.6, hits.get(0).vectorScore(), 1e-9);
        assertEquals(0.45, hits.get(1).score(), 1e-9, "0.5 * 0.9 cosine + 0.5 * 0.0 lexical");
        assertEquals(0.0, hits.get(1).lexicalScore(), 1e-9);
    }

    @Test
    void hybridAppliesTheOffsetAfterReranking() {
        float[] vector = new float[384];
        when(embedder.embed("kafka offsets")).thenReturn(vector);
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        when(store.findNearest(vector, 8, 0, null, List.of(), List.of())).thenReturn(List.of(
                new SearchHit(second, "Second", 0, "kafka offsets", 0.5),
                new SearchHit(first, "First", 0, "unrelated body", 0.9)));
        SearchRequest request = new SearchRequest("kafka offsets", 1, 1, null, null, true);

        List<SearchHit> hits = searchHits(request);

        assertEquals(1, hits.size());
        assertEquals(first, hits.get(0).documentId(),
                "page 2 of the hybrid ranking, not of the vector ranking");
    }

    @Test
    void hybridCapsTheCandidateWindowForDeepOffsets() {
        float[] vector = new float[384];
        when(embedder.embed("q")).thenReturn(vector);

        searchHits(new SearchRequest("q", 50, 100_000, null, null, true));

        verify(store).findNearest(vector, SearchService.MAX_CANDIDATES, 0, null, List.of(), List.of());
    }

    @Test
    void hybridLeavesTheVectorOrderAloneWhenTheQueryHasNoContentWords() {
        float[] vector = new float[384];
        when(embedder.embed("how do i do it")).thenReturn(vector);
        UUID best = UUID.randomUUID();
        UUID worse = UUID.randomUUID();
        when(store.findNearest(vector, 4, 0, null, List.of(), List.of())).thenReturn(List.of(
                new SearchHit(best, "A", 0, "anything at all", 0.9),
                new SearchHit(worse, "B", 0, "something else", 0.2)));

        List<SearchHit> hits = searchHits(new SearchRequest("how do i do it", 1, null, null,
                null, true));

        assertEquals(best, hits.get(0).documentId());
        assertEquals(0.45, hits.get(0).score(), 1e-9, "no terms means the blend is half the cosine");
    }

    @Test
    void passesNormalizedKeywordsThroughBothPaths() {
        float[] vector = new float[384];
        when(embedder.embed("q")).thenReturn(vector);

        searchHits(new SearchRequest("q", 5, null, null, null, false,
                List.of(" Kafka ", "EVENTS", "kafka")));
        verify(store).findNearest(vector, 5, 0, null, List.of(), List.of("kafka", "events"));

        searchHits(new SearchRequest("q", 5, null, null, null, true,
                List.of("Kafka")));
        verify(store).findNearest(vector, 20, 0, null, List.of(), List.of("kafka"));
    }

    @Test
    void semanticHitsCarryASnippetOfTheBestSentence() {
        float[] vector = new float[384];
        when(embedder.embed("consumers read events")).thenReturn(vector);
        when(store.findNearest(vector, 5, 0, null, List.of(), List.of())).thenReturn(List.of(
                new SearchHit(UUID.randomUUID(), "Kafka", 0,
                        "Bread is dense. Consumers read events from the log.", 0.7)));

        SearchHit hit = searchHits(new SearchRequest("consumers read events", null)).get(0);

        assertEquals("Consumers read events from the log.", hit.snippet().text());
        assertEquals(List.of("consumers", "read", "events"), hit.snippet().terms());
    }

    @Test
    void hybridHitsCarryASnippetToo() {
        float[] vector = new float[384];
        when(embedder.embed("kafka offsets")).thenReturn(vector);
        when(store.findNearest(vector, 4, 0, null, List.of(), List.of())).thenReturn(List.of(
                new SearchHit(UUID.randomUUID(), "Kafka", 0,
                        "Bread rises slowly. Kafka tracks offsets per group.", 0.4)));

        SearchHit hit = searchHits(new SearchRequest("kafka offsets", 1, null, null, null,
                true)).get(0);

        assertEquals("Kafka tracks offsets per group.", hit.snippet().text());
    }

    @Test
    void relatedUsesTheChunksOwnEmbeddingAndLeavesItOut() {
        UUID documentId = UUID.randomUUID();
        float[] vector = new float[384];
        vector[3] = 0.25f;
        when(store.findEmbedding(documentId, 1)).thenReturn(Optional.of(vector));
        List<SearchHit> neighbours = List.of(
                new SearchHit(UUID.randomUUID(), "Other doc", 0, "related text", 0.8));
        when(store.findNearestExcluding(vector, documentId, 1, 5)).thenReturn(neighbours);

        assertEquals(neighbours, service.related(documentId, 1, 5));
        verify(store).findNearestExcluding(vector, documentId, 1, 5);
    }

    @Test
    void relatedFailsWhenTheChunkHasNoEmbedding() {
        UUID documentId = UUID.randomUUID();
        when(store.findEmbedding(documentId, 0)).thenReturn(Optional.empty());

        assertThrows(ChunkNotIndexedException.class, () -> service.related(documentId, 0, 5));
        verify(store, never()).findNearestExcluding(any(), any(), anyInt(), anyInt());
    }

    @Test
    void keywordModeRanksByWordOverlapWithoutEmbeddingTheQuery() {
        UUID best = UUID.randomUUID();
        UUID partial = UUID.randomUUID();
        when(store.findByKeywords(List.of("consumers", "read", "events"), 8, null, List.of(),
                List.of())).thenReturn(List.of(
                new SearchHit(partial, "B", 0, "consumers only", 0.0),
                new SearchHit(best, "A", 0, "consumers read events here", 0.0)));

        List<SearchHit> hits = searchHits(new SearchRequest("how do consumers read events", 2,
                null, null, null, null, null, "keyword"));

        assertEquals(2, hits.size());
        assertEquals(best, hits.get(0).documentId());
        assertEquals(1.0, hits.get(0).score(), 1e-9);
        assertEquals(1.0, hits.get(0).lexicalScore(), 1e-9);
        assertEquals(0.0, hits.get(0).vectorScore(), 1e-9, "no vector is involved in keyword mode");
        assertEquals(1.0 / 3.0, hits.get(1).score(), 1e-9);
        verify(embedder, never()).embed(any());
    }

    @Test
    void keywordModePagesAfterRanking() {
        UUID both = UUID.randomUUID();
        UUID one = UUID.randomUUID();
        when(store.findByKeywords(List.of("kafka", "offsets"), 8, null, List.of(), List.of()))
                .thenReturn(List.of(
                        new SearchHit(one, "A", 0, "kafka only", 0.0),
                        new SearchHit(both, "B", 0, "kafka offsets", 0.0)));

        List<SearchHit> hits = searchHits(new SearchRequest("kafka offsets", 1, 1, null, null,
                null, null, "keyword"));

        assertEquals(1, hits.size());
        assertEquals(one, hits.get(0).documentId(),
                "the weaker overlap is second, and offset 1 takes the second row");
    }

    @Test
    void keywordModeWithNoContentWordsMatchesNothing() {
        List<SearchHit> hits = searchHits(new SearchRequest("how do i do it", 5, null, null,
                null, null, null, "keyword"));

        assertEquals(List.of(), hits);
        verify(store, never()).findByKeywords(any(), anyInt(), any(), any(), any());
        verify(embedder, never()).embed(any());
    }

    @Test
    void groupingKeepsOneHitPerDocumentAndPagesTheCollapsedList() {
        float[] vector = new float[384];
        when(embedder.embed("q")).thenReturn(vector);
        UUID docA = UUID.randomUUID();
        UUID docB = UUID.randomUUID();
        when(store.findNearest(vector, 8, 0, null, List.of(), List.of())).thenReturn(List.of(
                new SearchHit(docA, "A", 0, "first chunk", 0.9),
                new SearchHit(docA, "A", 1, "second chunk", 0.8),
                new SearchHit(docB, "B", 0, "other doc", 0.7)));

        List<SearchHit> hits = searchHits(new SearchRequest("q", 2, null, null, null, null,
                null, null, true));

        assertEquals(2, hits.size());
        assertEquals(List.of(docA, docB), hits.stream().map(SearchHit::documentId).toList(),
                "one row per document, best chunk first");
        assertEquals(0, hits.get(0).chunkIndex(), "the surviving hit is the best chunk of its document");
    }

    @Test
    void groupingPagesAfterCollapsing() {
        float[] vector = new float[384];
        when(embedder.embed("q")).thenReturn(vector);
        UUID docA = UUID.randomUUID();
        UUID docB = UUID.randomUUID();
        when(store.findNearest(vector, 8, 0, null, List.of(), List.of())).thenReturn(List.of(
                new SearchHit(docA, "A", 0, "first", 0.9),
                new SearchHit(docA, "A", 1, "second", 0.8),
                new SearchHit(docB, "B", 0, "third", 0.7)));

        List<SearchHit> hits = searchHits(new SearchRequest("q", 1, 1, null, null, null, null,
                null, true));

        assertEquals(1, hits.size());
        assertEquals(docB, hits.get(0).documentId(), "page 2 of the collapsed ranking");
    }

    @Test
    void hybridAndKeywordModesGroupToo() {
        float[] vector = new float[384];
        when(embedder.embed("kafka")).thenReturn(vector);
        UUID docA = UUID.randomUUID();
        UUID docB = UUID.randomUUID();
        when(store.findNearest(vector, 8, 0, null, List.of(), List.of())).thenReturn(List.of(
                new SearchHit(docA, "A", 0, "kafka first", 0.9),
                new SearchHit(docA, "A", 1, "kafka second", 0.8),
                new SearchHit(docB, "B", 0, "kafka third", 0.7)));
        when(store.findByKeywords(List.of("kafka", "offsets"), 8, null, List.of(), List.of()))
                .thenReturn(List.of(
                        new SearchHit(docA, "A", 0, "kafka offsets", 0.0),
                        new SearchHit(docA, "A", 1, "kafka only", 0.0),
                        new SearchHit(docB, "B", 0, "offsets alone", 0.0)));

        List<SearchHit> hybrid = searchHits(new SearchRequest("kafka", 2, null, null, null,
                true, null, null, true));
        List<SearchHit> keyword = searchHits(new SearchRequest("kafka offsets", 2, null, null,
                null, null, null, "keyword", true));

        assertEquals(List.of(docA, docB), hybrid.stream().map(SearchHit::documentId).toList());
        assertEquals(List.of(docA, docB), keyword.stream().map(SearchHit::documentId).toList());
    }

    @Test
    void explainNamesTheQueryWordsTheChunkAndItsKeywordsContain() {
        float[] vector = new float[384];
        when(embedder.embed("how do consumers read events")).thenReturn(vector);
        when(store.findNearest(vector, 5, 0, null, List.of(), List.of())).thenReturn(List.of(
                new SearchHit(UUID.randomUUID(), "Kafka", 0,
                        "Consumers read the log at their own pace.", List.of("consumers", "log"),
                        0.8, 0.8, 0.0)));

        SearchHit hit = searchHits(new SearchRequest("how do consumers read events", null,
                null, null, null, null, null, null, null, true)).get(0);

        assertEquals(List.of("consumers", "read"), hit.explanation().matchedTerms());
        assertEquals(List.of("consumers"), hit.explanation().keywordsMatched(),
                "only the query words that are also stored keyword tags");
    }

    @Test
    void hitsCarryNoExplanationUnlessAsked() {
        float[] vector = new float[384];
        when(embedder.embed("kafka")).thenReturn(vector);
        when(store.findNearest(vector, 5, 0, null, List.of(), List.of())).thenReturn(List.of(
                new SearchHit(UUID.randomUUID(), "Kafka", 0, "kafka notes", 0.8)));

        SearchHit hit = searchHits(new SearchRequest("kafka", null)).get(0);

        assertEquals(null, hit.explanation());
    }

    @Test
    void reportsTheTimeItSpentEmbeddingAndQuerying() {
        float[] vector = new float[384];
        when(embedder.embed("kafka offsets")).thenReturn(vector);
        when(store.findNearest(vector, 5, 0, null, List.of(), List.of())).thenReturn(List.of(
                new SearchHit(UUID.randomUUID(), "Kafka notes", 0, "Kafka is...", 0.9)));

        SearchResponse response = service.search(new SearchRequest("kafka offsets", null));

        assertEquals(1, response.hits().size());
        assertTrue(response.tookMs() >= 0, "a duration, not a guess");
        assertTrue(response.embeddingMs() >= 0);
        assertTrue(response.queryMs() >= 0);
        assertTrue(response.tookMs() + 0.002 >= response.embeddingMs() + response.queryMs(),
                "both halves are measured inside the total, so they cannot add up to more");
    }

    @Test
    void keywordModeReportsNoEmbeddingTime() {
        when(store.findByKeywords(any(), anyInt(), any(), any(), any())).thenReturn(List.of());

        SearchResponse response = service.search(new SearchRequest("q", 5, null, null, null,
                null, null, "keyword"));

        assertEquals(0.0, response.embeddingMs(), "keyword mode computes no embedding");
        verify(embedder, never()).embed(any());
    }

    @Test
    void recordsTheLatencyTimers() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        SearchService timed = new SearchService(embedder, store, registry);
        when(embedder.embed("q")).thenReturn(new float[384]);
        when(store.findNearest(any(float[].class), anyInt(), anyInt(), any(), any(), any()))
                .thenReturn(List.of());

        timed.search(new SearchRequest("q", null));

        assertEquals(1, registry.get(SearchService.LATENCY_METRIC).timer().count());
        assertEquals(1, registry.get(SearchService.EMBEDDING_METRIC).timer().count());
        assertEquals(1, registry.get(SearchService.QUERY_METRIC).timer().count());
    }
}
