package com.docmind.api;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(StatsController.class)
class StatsControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private StatsService service;

    @Test
    void returnsTheIndexCounts() throws Exception {
        when(service.stats()).thenReturn(new StatsResponse(3, 12, 10, 9));

        mockMvc.perform(get("/api/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documents").value(3))
                .andExpect(jsonPath("$.chunks").value(12))
                .andExpect(jsonPath("$.embeddedChunks").value(10))
                .andExpect(jsonPath("$.chunksWithKeywords").value(9));
    }

    @Test
    void anEmptyIndexAnswersZeros() throws Exception {
        when(service.stats()).thenReturn(new StatsResponse(0, 0, 0, 0));

        mockMvc.perform(get("/api/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documents").value(0))
                .andExpect(jsonPath("$.chunks").value(0));
    }
}
