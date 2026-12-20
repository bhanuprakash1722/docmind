package com.docmind.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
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
    void modeDefaultsToSemanticAndHonoursTheHybridShortcut() {
        assertEquals(SearchMode.SEMANTIC, new SearchRequest("q", null).modeOrDefault());
        assertEquals(SearchMode.HYBRID, new SearchRequest("q", 5, null, null, null, true)
                .modeOrDefault());
        assertEquals(SearchMode.KEYWORD, new SearchRequest("q", 5, null, null, null, null, null,
                "keyword").modeOrDefault());
        assertEquals(SearchMode.SEMANTIC, new SearchRequest("q", 5, null, null, null, null, null,
                " SEMANTIC ").modeOrDefault());
    }

    @Test
    void anExplicitModeWinsOverTheHybridShortcut() {
        SearchRequest request = new SearchRequest("q", 5, null, null, null, true, null, "keyword");

        assertEquals(SearchMode.KEYWORD, request.modeOrDefault());
    }

    @Test
    void explainIsOffUnlessAskedFor() {
        assertFalse(new SearchRequest("q", null).explainOrDefault());
        assertTrue(new SearchRequest("q", 5, null, null, null, null, null, null, null, true)
                .explainOrDefault());
    }

    @Test
    void groupByDocumentIsOffUnlessAskedFor() {
        assertFalse(new SearchRequest("q", null).groupByDocumentOrDefault());
        assertTrue(new SearchRequest("q", 5, null, null, null, null, null, null, true)
                .groupByDocumentOrDefault());
    }

    @Test
    void anUnknownModeIsRejected() {
        SearchRequest request = new SearchRequest("q", 5, null, null, null, null, null, "fuzzy");

        InvalidRequestException error = assertThrows(InvalidRequestException.class,
                request::modeOrDefault);
        assertEquals("mode", error.getField());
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
