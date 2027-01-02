# Roadmap

One meaningful step per day.

## Week 1 - api-service core
1. [done, Day 1] Repo scaffold: README, compose, CI, aggregator pom, service skeletons
2. [done, Day 2] Document entity + repository + CRUD endpoints
3. [done, Day 3] Text chunker (sentence-aware, ~500 char windows, overlap) + unit tests
4. [done, Day 4] Validation + error handling + controller slice tests
5. [done, Day 5] pgvector schema (chunks table) + JdbcTemplate chunk store
6. [done, Day 6] Dockerfiles for both services

## Week 2 - embeddings + pipeline
7. [done, Day 7] Embedder interface + deterministic fake for tests
8. [done, Day 8] DJL local embedder (all-MiniLM-L6-v2 ONNX, mean pooling, L2 normalize)
9. [done, Day 9] Kafka topic config + DocumentCreated event + producer in api-service
10. [done, Day 10] indexer-service consumer: embed chunks, store vectors (idempotent on chunkId)
11. [done, Day 11] Integration test with EmbeddedKafka + fake embedder
12. [done, Day 12] First end-to-end local run documented

## Week 3 - search + hardening
13. [done, Day 13] POST /api/search: query embedding + pgvector cosine top-k
14. [done, Day 14] Search ranking tests (fixtures with known vectors)
15. [done, Day 15] Title/tag filters + pagination on search
16. [done, Day 16] Actuator health/metrics, embedding latency metric
17. [done, Day 17] Second AI feature: extractive keyword tagging of chunks
18. [done, Day 18] Architecture diagram + README polish

## Week 4 - retrieval quality
19. [done, Day 19] Hybrid search: blend vector similarity with word overlap, expose each hit's keywords and both score components
20. [done, Day 20] Keyword filter on search: chunk-level keyword tags, any-of matching, GIN index
21. [done, Day 21] Snippets: the best-matching sentence per hit, with the query words it matched
22. [done, Day 22] "More like this": the chunks nearest to a stored chunk by its own embedding
23. [done, Day 23] Chunk listing: GET /api/documents/{id}/chunks with preview, keywords and embedded flag
24. [done, Day 24] Reindex endpoint: republish document-created so a document that failed to index can be retried
25. [done, Day 25] Keyword search mode: rank by word overlap alone, so unindexed chunks are searchable
26. [done, Day 26] Indexing progress on a single-document read: chunk and embedded-chunk counts
27. [done, Day 27] groupByDocument: collapse hits to one per document before paging
28. [done, Day 28] Full-text index for keyword mode: generated tsvector column + GIN index
29. [done, Day 29] Search explanations: each hit reports the query words its text and keyword tags contain
30. [done, Day 30] Index stats endpoint: documents, chunks, embedded chunks and keyword-tagged chunks

## Week 5 - usable
31. [done, Day 31] Demo page served by api-service: search box, modes, filters, hits with snippets, and a form to add a document
32. [done, Day 32] Retrieval evaluation: fixed corpus and golden queries, recall@k and MRR for the embedding pipeline against the word-overlap baseline
33. [done, Day 33] Hybrid ranking in the evaluation: one shared blend (`HybridScore`) measured next to semantic and keyword
34. [done, Day 34] Confusable corpus: competing notes so exact words and meaning disagree, and the blend separates from cosine alone
35. [done, Day 35] Search latency: tookMs on the response split into embedding and query time, the same three numbers as Micrometer timers, and a measured breakdown
36. [done, Day 36] Tag facets on search: document tags with counts, counted from the rows the hits came from, and clickable in the demo page
37. [done, Day 37] Paging on the demo page: Previous/Next over the ranking, and every change of query, mode, page size or filter drops back to page one
38. [done, Day 38] "More like this" on every hit in the demo page, using the related-chunks endpoint
39. [done, Day 39] Document view in the demo page: document list, indexing progress, chunk list with previews, and a reindex button
40. [done, Day 40] Deleting a document removes its chunks, and the index counts stop including chunks whose document is gone
41. [done, Day 41] An event that outlives its document: the indexer skips a document that is gone, and the insert is conditional so a delete mid-flight cannot put chunks back
42. [done, Day 42] Compose healthchecks and depends_on: condition: service_healthy, so a cold start waits for Postgres and Kafka instead of retrying
