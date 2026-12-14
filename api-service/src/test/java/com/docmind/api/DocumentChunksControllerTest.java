package com.docmind.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(DocumentChunksController.class)
class DocumentChunksControllerTest {

    private static final String URL = "/api/documents/{documentId}/chunks";

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private DocumentChunksService service;

    @Test
    void returnsChunksWithPreviewKeywordsAndIndexedFlag() throws Exception {
        UUID documentId = UUID.randomUUID();
        when(service.chunks(documentId)).thenReturn(List.of(
                new ChunkSummary(0, "Kafka consumers read events", 46, List.of("consumers"), true),
                new ChunkSummary(1, "not embedded yet", 16, List.of(), false)));

        mockMvc.perform(get(URL, documentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].index").value(0))
                .andExpect(jsonPath("$[0].preview").value("Kafka consumers read events"))
                .andExpect(jsonPath("$[0].length").value(46))
                .andExpect(jsonPath("$[0].keywords[0]").value("consumers"))
                .andExpect(jsonPath("$[0].indexed").value(true))
                .andExpect(jsonPath("$[1].indexed").value(false));
    }

    @Test
    void anUnindexedDocumentReturnsAnEmptyList() throws Exception {
        UUID documentId = UUID.randomUUID();
        when(service.chunks(any())).thenReturn(List.of());

        mockMvc.perform(get(URL, documentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void anUnknownDocumentIsNotFound() throws Exception {
        UUID documentId = UUID.randomUUID();
        when(service.chunks(any())).thenThrow(new DocumentNotFoundException(documentId));

        mockMvc.perform(get(URL, documentId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("document_not_found"));
    }
}
