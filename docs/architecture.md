# Architecture

```mermaid
flowchart LR
    client([client])

    subgraph api[api-service :8081]
        docs[Document CRUD<br/>+ tags]
        search[POST /api/search<br/>title/tag filters, limit/offset]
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
    search -- "cosine distance, ORDER BY embedding <=> query" --> pg
```

Both services also expose `/actuator/health` and `/actuator/metrics`; every embedding call is timed under `docmind.embedding.latency`.

- api-service owns documents and tags and publishes the event; the indexer-service does the chunking, embedding and keyword extraction, writing chunk text first and vectors and keywords after.
- Indexing is idempotent on chunk id (derived from document id and chunk index): redelivered events do not create duplicate rows.
- Search embeds the query with the identical model so vectors live in the same space, filters by title and tags, and ranks chunks by cosine distance.
- Embedder is an interface: tests use a deterministic fake; another ONNX sentence transformer can replace the local model without touching callers.
- Keywords are stored per chunk but not yet returned by the search API.
