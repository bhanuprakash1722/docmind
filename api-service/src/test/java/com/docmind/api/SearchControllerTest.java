package com.docmind.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(SearchController.class)
class SearchControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private SearchService service;

    @Test
    void returnsRankedHits() throws Exception {
        UUID docId = UUID.randomUUID();
        when(service.search(any(SearchRequest.class)))
                .thenReturn(List.of(new SearchHit(docId, "Kafka notes", 0, "Kafka is...", 0.91)));

        mockMvc.perform(post("/api/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"how do consumers read events?\",\"limit\":5}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].documentId").value(docId.toString()))
                .andExpect(jsonPath("$[0].title").value("Kafka notes"))
                .andExpect(jsonPath("$[0].chunkIndex").value(0))
                .andExpect(jsonPath("$[0].content").value("Kafka is..."))
                .andExpect(jsonPath("$[0].score").value(0.91));
    }

    @Test
    void hybridFlagIsBoundAndHitsCarryKeywordsAndComponentScores() throws Exception {
        UUID docId = UUID.randomUUID();
        when(service.search(any(SearchRequest.class))).thenReturn(List.of(
                new SearchHit(docId, "Kafka notes", 0, "consumers read events",
                        List.of("consumers", "events"), 0.8, 0.6, 1.0)));

        mockMvc.perform(post("/api/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"how do consumers read events\",\"hybrid\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].keywords[0]").value("consumers"))
                .andExpect(jsonPath("$[0].score").value(0.8))
                .andExpect(jsonPath("$[0].vectorScore").value(0.6))
                .andExpect(jsonPath("$[0].lexicalScore").value(1.0));

        org.mockito.ArgumentCaptor<SearchRequest> captor =
                org.mockito.ArgumentCaptor.forClass(SearchRequest.class);
        org.mockito.Mockito.verify(service).search(captor.capture());
        org.junit.jupiter.api.Assertions.assertTrue(captor.getValue().hybridOrDefault());
    }

    @Test
    void hitsCarryTheirSnippet() throws Exception {
        UUID docId = UUID.randomUUID();
        when(service.search(any(SearchRequest.class))).thenReturn(List.of(
                new SearchHit(docId, "Kafka notes", 0, "Consumers read events.", List.of(),
                        0.9, 0.9, 0.0, new Snippet("Consumers read events.",
                                List.of("consumers")))));

        mockMvc.perform(post("/api/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"consumers\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].snippet.text").value("Consumers read events."))
                .andExpect(jsonPath("$[0].snippet.terms[0]").value("consumers"));
    }

    @Test
    void explanationIsSerializedWhenPresent() throws Exception {
        UUID docId = UUID.randomUUID();
        when(service.search(any(SearchRequest.class))).thenReturn(List.of(
                new SearchHit(docId, "Kafka notes", 0, "Consumers read events.", List.of(),
                        0.9, 0.9, 0.0, new Snippet("Consumers read events.", List.of("consumers")),
                        new Explanation(List.of("consumers", "read"), List.of("consumers")))));

        mockMvc.perform(post("/api/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"consumers read\",\"explain\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].explanation.matchedTerms[0]").value("consumers"))
                .andExpect(jsonPath("$[0].explanation.matchedTerms[1]").value("read"))
                .andExpect(jsonPath("$[0].explanation.keywordsMatched[0]").value("consumers"));
    }

    @Test
    void modeIsBound() throws Exception {
        when(service.search(any(SearchRequest.class))).thenReturn(List.of());

        mockMvc.perform(post("/api/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"q\",\"mode\":\"keyword\"}"))
                .andExpect(status().isOk());

        org.mockito.ArgumentCaptor<SearchRequest> captor =
                org.mockito.ArgumentCaptor.forClass(SearchRequest.class);
        org.mockito.Mockito.verify(service).search(captor.capture());
        org.junit.jupiter.api.Assertions.assertEquals(SearchMode.KEYWORD,
                captor.getValue().modeOrDefault());
    }

    @Test
    void limitIsOptional() throws Exception {
        when(service.search(any(SearchRequest.class))).thenReturn(List.of());

        mockMvc.perform(post("/api/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"offsets\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
    }

    @Test
    void blankQueryIsRejected() throws Exception {
        mockMvc.perform(post("/api/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.query").exists());
    }

    @Test
    void acceptsFiltersAndPagination() throws Exception {
        when(service.search(any(SearchRequest.class))).thenReturn(List.of());

        mockMvc.perform(post("/api/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"q\",\"limit\":10,\"offset\":40,"
                                + "\"titleContains\":\"kafka\",\"tags\":[\"ai\"]}"))
                .andExpect(status().isOk());

        org.mockito.ArgumentCaptor<SearchRequest> captor =
                org.mockito.ArgumentCaptor.forClass(SearchRequest.class);
        org.mockito.Mockito.verify(service).search(captor.capture());
        SearchRequest bound = captor.getValue();
        org.junit.jupiter.api.Assertions.assertEquals(10, bound.limit());
        org.junit.jupiter.api.Assertions.assertEquals(40, bound.offset());
        org.junit.jupiter.api.Assertions.assertEquals("kafka", bound.titleContains());
        org.junit.jupiter.api.Assertions.assertEquals(List.of("ai"), bound.tags());
    }

    @Test
    void keywordFilterIsBoundAndTooManyKeywordsAreRejected() throws Exception {
        when(service.search(any(SearchRequest.class))).thenReturn(List.of());

        mockMvc.perform(post("/api/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"q\",\"keywords\":[\" Kafka \",\"events\"]}"))
                .andExpect(status().isOk());

        org.mockito.ArgumentCaptor<SearchRequest> captor =
                org.mockito.ArgumentCaptor.forClass(SearchRequest.class);
        org.mockito.Mockito.verify(service).search(captor.capture());
        org.junit.jupiter.api.Assertions.assertEquals(List.of("kafka", "events"),
                captor.getValue().keywordsOrEmpty());

        String tooMany = java.util.stream.IntStream.range(0, 11)
                .mapToObj(i -> "\"kw" + i + "\"")
                .reduce((a, b) -> a + "," + b).orElseThrow();
        mockMvc.perform(post("/api/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"q\",\"keywords\":[" + tooMany + "]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.keywords").exists());
    }

    @Test
    void negativeOffsetIsRejected() throws Exception {
        mockMvc.perform(post("/api/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"q\",\"offset\":-1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.offset").exists());
    }

    @Test
    void tooManyTagFiltersAreRejected() throws Exception {
        String tags = java.util.stream.IntStream.range(0, 21)
                .mapToObj(i -> "\"tag" + i + "\"")
                .reduce((a, b) -> a + "," + b).orElseThrow();

        mockMvc.perform(post("/api/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"q\",\"tags\":[" + tags + "]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.tags").exists());
    }

    @Test
    void blankTagFilterIsRejected() throws Exception {
        mockMvc.perform(post("/api/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"q\",\"tags\":[\"  \"]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void limitOutOfRangeIsRejected() throws Exception {
        mockMvc.perform(post("/api/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"q\",\"limit\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.limit").exists());

        mockMvc.perform(post("/api/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"q\",\"limit\":51}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.limit").exists());
    }
}
