package com.docmind.api;

import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Semantic search: embeds the query with the same model the indexer used for the
 * chunks, then asks pgvector for the nearest chunk embeddings by cosine distance,
 * optionally narrowed by title/tag filters and paged with limit/offset.
 */
@Service
public class SearchService {

    private final Embedder embedder;
    private final SearchStore store;

    public SearchService(Embedder embedder, SearchStore store) {
        this.embedder = embedder;
        this.store = store;
    }

    public List<SearchHit> search(SearchRequest request) {
        float[] queryVector = embedder.embed(request.query());
        return store.findNearest(queryVector, request.limitOrDefault(), request.offsetOrDefault(),
                request.titleContainsOrNull(), request.tagsOrEmpty());
    }
}
