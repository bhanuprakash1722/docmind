package com.docmind.api;

import org.springframework.stereotype.Service;

/** Serves the index counts behind the stats endpoint. */
@Service
public class StatsService {

    private final StatsStore store;

    public StatsService(StatsStore store) {
        this.store = store;
    }

    public StatsResponse stats() {
        return store.read();
    }
}
