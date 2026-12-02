package com.docmind.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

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
    void tagsAreTrimmedLowercasedAndDeduplicated() {
        SearchRequest request = new SearchRequest("q", null, null, null,
                List.of(" AI ", "kafka", "ai"));

        assertEquals(List.of("ai", "kafka"), request.tagsOrEmpty());
    }
}
