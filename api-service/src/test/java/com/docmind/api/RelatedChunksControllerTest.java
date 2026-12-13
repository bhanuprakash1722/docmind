package com.docmind.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(RelatedChunksController.class)
class RelatedChunksControllerTest {

    private static final String URL = "/api/documents/{documentId}/chunks/{chunkIndex}/related";

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private SearchService service;

    @Test
    void returnsNeighbouringChunks() throws Exception {
        UUID documentId = UUID.randomUUID();
        when(service.related(documentId, 1, 5)).thenReturn(List.of(
                new SearchHit(UUID.randomUUID(), "Other doc", 0, "related text", 0.8)));

        mockMvc.perform(get(URL, documentId, 1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].title").value("Other doc"))
                .andExpect(jsonPath("$[0].content").value("related text"))
                .andExpect(jsonPath("$[0].score").value(0.8));
    }

    @Test
    void limitDefaultsToFiveAndCanBeSet() throws Exception {
        UUID documentId = UUID.randomUUID();
        when(service.related(any(), anyInt(), anyInt())).thenReturn(List.of());

        mockMvc.perform(get(URL, documentId, 0)).andExpect(status().isOk());
        Mockito.verify(service).related(documentId, 0, 5);

        mockMvc.perform(get(URL, documentId, 0).param("limit", "2"))
                .andExpect(status().isOk());
        Mockito.verify(service).related(documentId, 0, 2);
    }

    @Test
    void unindexedChunkIsNotFound() throws Exception {
        UUID documentId = UUID.randomUUID();
        when(service.related(any(), anyInt(), anyInt()))
                .thenThrow(new ChunkNotIndexedException(documentId, 0));

        mockMvc.perform(get(URL, documentId, 0))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("chunk_not_indexed"))
                .andExpect(jsonPath("$.message").value(
                        "Chunk not indexed: document " + documentId + ", chunk 0"));
    }

    @Test
    void badLimitIsRejected() throws Exception {
        UUID documentId = UUID.randomUUID();

        mockMvc.perform(get(URL, documentId, 0).param("limit", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.limit").exists());

        mockMvc.perform(get(URL, documentId, 0).param("limit", "51"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.limit").exists());
    }

    @Test
    void negativeChunkIndexIsRejected() throws Exception {
        mockMvc.perform(get(URL, UUID.randomUUID(), -1))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.chunkIndex").exists());
    }
}
