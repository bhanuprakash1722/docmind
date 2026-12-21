package com.docmind.api;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * How much is in the index right now: documents, chunks, embedded chunks and keyword-tagged
 * chunks. Useful as a smoke check after indexing and as the number a README can quote.
 */
@RestController
@RequestMapping("/api/stats")
public class StatsController {

    private final StatsService service;

    public StatsController(StatsService service) {
        this.service = service;
    }

    @GetMapping
    public StatsResponse stats() {
        return service.stats();
    }
}
