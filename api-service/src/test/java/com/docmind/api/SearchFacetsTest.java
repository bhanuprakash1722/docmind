package com.docmind.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Facets have to describe the hits they arrive with, so the test that matters here is the one
 * that compares them: for every facet, the same search narrowed by that tag must return exactly
 * as many distinct documents as the facet claims. The store is a fake that applies the same
 * title/tag/keyword filters in memory, so the comparison runs without a database.
 */
class SearchFacetsTest {

    private static final UUID DOC_KAFKA = UUID.fromString("00000000-0000-4000-8000-00000000000a");
    private static final UUID DOC_DOCKER = UUID.fromString("00000000-0000-4000-8000-00000000000b");
    private static final UUID DOC_TRAVEL = UUID.fromString("00000000-0000-4000-8000-00000000000c");

    private final Embedder embedder = mock(Embedder.class);
    private final List<SearchHit> rows = List.of(
            // Two chunks of one document: a facet counts the document once, not the chunks.
            row(DOC_KAFKA, "Kafka notes", 0, "consumers read events", List.of("kafka", "ai")),
            row(DOC_KAFKA, "Kafka notes", 1, "offsets and partitions", List.of("kafka")),
            row(DOC_DOCKER, "Docker notes", 0, "compose runs services", List.of("ai", "infra")),
            row(DOC_TRAVEL, "Tokyo, day one", 0, "monorail into town", List.of("travel")));
    private final FilteringStore store = new FilteringStore(rows);
    private final SearchService service = new SearchService(embedder, store);

    @BeforeEach
    void embedAnyQueryToTheSameVector() {
        when(embedder.embed(any())).thenReturn(new float[384]);
    }

    @Test
    void everyFacetCountsWhatTheSameFilterWouldReturn() {
        SearchResponse all = service.search(request(null, true));
        assertFalse(all.facets().isEmpty(), "facets were asked for");

        for (SearchFacet facet : all.facets()) {
            SearchResponse narrowed = service.search(request(List.of(facet.tag()), false));
            long documents = narrowed.hits().stream().map(SearchHit::documentId).distinct().count();
            assertEquals(facet.count(), documents,
                    "facet " + facet.tag() + " claims " + facet.count()
                            + " documents, the same filter returns " + documents);
        }
    }

    @Test
    void aFacetCountsDocumentsNotChunks() {
        SearchResponse all = service.search(request(null, true));

        assertEquals(1, facet(all, "kafka").count(),
                "the Kafka note has two chunks tagged kafka and is still one document");
        assertEquals(2, facet(all, "ai").count(),
                "ai sits on the Kafka note and the Docker note: two documents");
        assertEquals(1, facet(all, "travel").count());
    }

    @Test
    void facetsAreOrderedByCountThenName() {
        SearchResponse all = service.search(request(null, true));

        List<String> tags = all.facets().stream().map(SearchFacet::tag).toList();
        assertEquals(List.of("ai", "infra", "kafka", "travel"), tags);
    }

    @Test
    void facetsAreCappedAtTen() {
        List<SearchHit> manyTags = new ArrayList<>();
        for (int i = 0; i < 15; i++) {
            manyTags.add(row(UUID.randomUUID(), "note " + i, 0, "text " + i, List.of("tag" + i)));
        }
        SearchService serviceWithMany = new SearchService(embedder, new FilteringStore(manyTags));

        SearchResponse all = serviceWithMany.search(request(null, true));

        assertEquals(SearchService.MAX_FACETS, all.facets().size());
    }

    @Test
    void noFacetsUnlessTheyAreAskedFor() {
        SearchResponse plain = service.search(request(null, false));

        assertTrue(plain.facets().isEmpty(), "facets cost a wider fetch, so they are opt-in");
    }

    @Test
    void facetsCostNoSecondQuery() {
        store.clear();

        service.search(request(null, true));

        assertEquals(1, store.queries(), "one query answered both the hits and the facets");
    }

    @Test
    void facetsRespectTheFiltersAlreadyApplied() {
        SearchResponse filtered = service.search(new SearchRequest("q", 50, 0, null,
                List.of("ai"), null, null, null, null, null, true));

        assertEquals(2, filtered.hits().stream().map(SearchHit::documentId).distinct().count(),
                "two documents carry ai");
        assertEquals(List.of("ai", "infra", "kafka"),
                filtered.facets().stream().map(SearchFacet::tag).toList(),
                "the travel tag is not in the narrowed window, so it is not offered");
    }

    private static SearchRequest request(List<String> tags, boolean facets) {
        return new SearchRequest("q", 50, 0, null, tags, null, null, null, null, null, facets);
    }

    private static SearchFacet facet(SearchResponse response, String tag) {
        return response.facets().stream().filter(f -> f.tag().equals(tag)).findFirst()
                .orElseThrow(() -> new AssertionError("no facet for " + tag + ": "
                        + response.facets()));
    }

    private static SearchHit row(UUID documentId, String title, int chunkIndex, String content,
            List<String> tags) {
        return new SearchHit(documentId, title, chunkIndex, content, List.of(), tags, 0.5, 0.5, 0.0,
                null, null);
    }

    /**
     * A store that answers from memory and applies the filters the real SQL applies, so a test
     * can compare facets with the hits the same filter returns. It also counts its queries,
     * which is how the "facets cost no second query" claim is checked.
     */
    private static final class FilteringStore extends SearchStore {

        private final List<SearchHit> rows;
        private int queries;

        private FilteringStore(List<SearchHit> rows) {
            super(null);
            this.rows = rows;
        }

        @Override
        public List<SearchHit> findNearest(float[] queryVector, int limit, int offset,
                String titleContains, List<String> tags, List<String> keywords) {
            queries++;
            List<SearchHit> matching = rows.stream()
                    .filter(row -> titleContains == null
                            || row.title().toLowerCase().contains(titleContains))
                    .filter(row -> tags == null || tags.isEmpty()
                            || row.tags().stream().anyMatch(tags::contains))
                    .filter(row -> keywords == null || keywords.isEmpty()
                            || row.keywords().stream().anyMatch(keywords::contains))
                    .sorted(Comparator.comparingDouble(SearchHit::score).reversed()
                            .thenComparing(SearchHit::documentId)
                            .thenComparingInt(SearchHit::chunkIndex))
                    .toList();
            return matching.stream().skip(offset).limit(limit).toList();
        }

        private void clear() {
            queries = 0;
        }

        private int queries() {
            return queries;
        }
    }
}
