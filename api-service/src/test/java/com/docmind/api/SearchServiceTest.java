package com.docmind.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SearchServiceTest {

    private final Embedder embedder = mock(Embedder.class);
    private final SearchStore store = mock(SearchStore.class);
    private final SearchService service = new SearchService(embedder, store);

    @Test
    void embedsTheQueryAndReturnsNearestChunks() {
        float[] vector = new float[384];
        vector[0] = 1f;
        when(embedder.embed("kafka offsets")).thenReturn(vector);
        List<SearchHit> hits = List.of(
                new SearchHit(UUID.randomUUID(), "Kafka notes", 0, "Kafka is...", 0.93));
        when(store.findNearest(vector, 5, 0, null, List.of())).thenReturn(hits);

        List<SearchHit> result = service.search(new SearchRequest("kafka offsets", null));

        assertEquals(hits, result);
        verify(embedder).embed("kafka offsets");
        verify(store).findNearest(vector, 5, 0, null, List.of());
    }

    @Test
    void defaultsLimitToFiveAndOffsetToZero() {
        when(embedder.embed(eq("q"))).thenReturn(new float[384]);

        service.search(new SearchRequest("q", null));

        verify(store).findNearest(org.mockito.ArgumentMatchers.any(), eq(5), eq(0),
                org.mockito.ArgumentMatchers.isNull(), eq(List.of()));
    }

    @Test
    void passesAnExplicitLimitThrough() {
        float[] vector = new float[384];
        when(embedder.embed("q")).thenReturn(vector);

        service.search(new SearchRequest("q", 20));

        verify(store).findNearest(vector, 20, 0, null, List.of());
    }

    @Test
    void passesNormalizedFiltersAndOffsetThrough() {
        float[] vector = new float[384];
        when(embedder.embed("q")).thenReturn(vector);

        service.search(new SearchRequest("q", 10, 30, "  Kafka ", List.of(" AI ", "kafka", "ai")));

        verify(store).findNearest(vector, 10, 30, "kafka", List.of("ai", "kafka"));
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
        when(store.findNearest(vector, 10, 0, null, List.of())).thenReturn(storeOrder);

        assertEquals(storeOrder, service.search(new SearchRequest("q", 10)));
    }
}
