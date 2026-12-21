# Architecture

```mermaid
flowchart LR
    client([client])

    subgraph api[api-service :8081]
        docs[Document CRUD<br/>+ tags]
        search[POST /api/search<br/>filters, paging,<br/>optional hybrid rerank]
        qembed[query embedding]
    end

    subgraph idx[indexer-service :8082]
        consume[Kafka consumer]
        chunk[TextChunker]
        embed[embedding]
        kw[KeywordExtractor]
    end

    kafka{{Kafka<br/>docmind.document-created}}
    pg[(PostgreSQL + pgvector<br/>documents, document_tags,<br/>chunks: content, embedding, keywords)]
    model[[DJL + all-MiniLM-L6-v2<br/>ONNX, CPU]]

    client -- "POST /api/documents" --> docs
    docs -- "save" --> pg
    docs -- "DocumentCreated event" --> kafka
    kafka --> consume --> chunk --> embed --> kw
    chunk -- "chunks" --> pg
    embed -- "vectors" --> pg
    kw -- "keywords" --> pg
    embed -.-> model
    client -- "query" --> search --> qembed
    qembed -.-> model
    search -- "cosine candidates, ORDER BY embedding <=> query" --> pg
```

Both services also expose `/actuator/health` and `/actuator/metrics`; every embedding call is timed under `docmind.embedding.latency`.

- api-service owns documents and tags and publishes the event; the indexer-service does the chunking, embedding and keyword extraction, writing chunk text first and vectors and keywords after.
- Indexing is idempotent on chunk id (derived from document id and chunk index): redelivered events do not create duplicate rows.
- Search embeds the query with the identical model so vectors live in the same space, filters by title and tags, and ranks chunks by cosine distance.
- Embedder is an interface: tests use a deterministic fake; another ONNX sentence transformer can replace the local model without touching callers.
- Hybrid search (`hybrid: true`) uses the vector query only to fetch a candidate window, then
  reranks it by 0.5 * cosine + 0.5 * word overlap and takes the page from that order. The
  lexical half is computed in memory from the chunk text: the share of the query's content
  words that appear as whole words in the chunk.
- Keywords are stored per chunk and returned with every search hit; hybrid scoring reads the
  chunk text itself, so keyword extraction and reranking stay independent.
- The `keywords` filter asks whether a chunk's stored tags overlap the requested list
  (`c.keywords && ?::text[]`, answered by a GIN index on the column). It narrows the chunk,
  while `tags` narrows the document, and it applies to both semantic and hybrid search.
- Each hit carries a snippet: the chunk sentence covering most of the query's content words,
  chosen by `SnippetExtractor` in memory after the ranking, with the matched words listed
  in `snippet.terms`. Nothing is generated and nothing is stored.
- "More like this" reads a chunk's own embedding back from its row, parses the pgvector text
  and reruns the cosine query with the anchor chunk excluded, so related material needs no
  query text and no extra table.
- The chunk listing reads a document's chunks in order with a preview, their keyword tags and
  an embedded flag; it is how a client finds the chunk index for a related lookup.
- `POST /api/documents/{id}/reindex` republishes the same document-created event; the indexer's
  idempotent upsert makes a repeat safe, so a failed indexing run is retried without
  recreating the document.
- `mode: "keyword"` runs no embedding at all: PostgreSQL matches chunk text with a stored
  `content_tsv` column (generated from `content`, GIN-indexed) against one
  `plainto_tsquery` per query term, and the service ranks that window in memory by word
  overlap, so chunks that are not indexed yet are still searchable.
- A single-document read adds `indexing` (chunks, embeddedChunks, ready) from one aggregate
  query over `chunks`; the list endpoint skips it rather than paying a count per document.
- `groupByDocument` collapses the ranking to the best chunk per document before the offset is
  applied; semantic search then reads a wider candidate window so the grouped page can
  still be filled.
- `explain: true` adds `matchedTerms` and `keywordsMatched` to each hit, derived from the chunk
  text and its stored tags, so a ranking can be justified without another query.
- `GET /api/stats` returns the index shape (documents, chunks, embedded chunks, keyword-tagged
  chunks) from one aggregate statement, so it can be polled as an indexing smoke check.
