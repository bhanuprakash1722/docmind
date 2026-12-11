package com.docmind.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class SearchRequestTest {

    @Test
    void defaultsLimitAndOffset() {
        SearchRequest request = new SearchRequest("q", null);

        assertEquals(5, request.limitOrDefault());
        assertEquals(0, request.offsetOrDefault());
        assertNull(request.titleContainsOrNull());
        assertEquals(List.of(), request.tagsOrEmpty());
    }

    @Test
    void blankTitleFilterBecomesNull() {
        assertNull(new SearchRequest("q", null, null, "   ", null).titleContainsOrNull());
    }

    @Test
    void titleFilterIsTrimmedAndLowercased() {
        assertEquals("kafka", new SearchRequest("q", null, null, "  Kafka ", null).titleContainsOrNull());
    }

    @Test
    void hybridIsOffUnlessAskedFor() {
        assertFalse(new SearchRequest("q", null).hybridOrDefault());
        assertFalse(new SearchRequest("q", 5, null, null, null).hybridOrDefault());
        assertFalse(new SearchRequest("q", 5, null, null, null, null).hybridOrDefault());
        assertTrue(new SearchRequest("q", 5, null, null, null, true).hybridOrDefault());
    }

    @Test
    void keywordsAreTrimmedLowercasedAndDeduplicated() {
        SearchRequest request = new SearchRequest("q", 5, null, null, null, null,
                List.of(" Kafka ", "EVENTS", "kafka"));

        assertEquals(List.of("kafka", "events"), request.keywordsOrEmpty());
    }

    @Test
    void keywordsDefaultToEmpty() {
        assertEquals(List.of(), new SearchRequest("q", null).keywordsOrEmpty());
        assertEquals(List.of(), new SearchRequest("q", 5, null, null, null).keywordsOrEmpty());
        assertEquals(List.of(), new SearchRequest("q", 5, null, null, null, true).keywordsOrEmpty());
    }

    @Test
    void tagsAreTrimmedLowercasedAndDeduplicated() {
        SearchRequest request = new SearchRequest("q", null, null, null,
                List.of(" AI ", "kafka", "ai"));

        assertEquals(List.of("ai", "kafka"), request.tagsOrEmpty());
    }
}
