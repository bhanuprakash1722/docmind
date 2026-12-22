# End-to-end local run

This walks the full pipeline once: create documents through the REST API, watch the
indexer consume the events, chunk and embed the bodies locally, and verify the vectors
land in pgvector. Outputs below were captured from a real run on 2026-11-29
(PostgreSQL 14.25 + pgvector 0.8.7, Kafka 3.7.1 KRaft, both services as local jars;
the docker-compose flow runs the same services).

## 1. Infrastructure

```bash
docker compose up -d postgres kafka
```

Any Postgres with pgvector and any single-broker Kafka work. The schema is one file:

```bash
psql -h localhost -U docmind -d docmind -f db/init.sql
```

Both services default to `localhost:5432` (db/user/password `docmind`) and
`localhost:9092`, so no environment variables are needed locally.

## 2. Build and start the services

```bash
mvn -B verify                                    # also runs the whole test suite
java -jar indexer-service/target/indexer-service-0.1.0-SNAPSHOT.jar &
java -jar api-service/target/api-service-0.1.0-SNAPSHOT.jar &
```

Start order does not matter for correctness: both services declare the
`docmind.document-created` topic (3 partitions, 1 replica), so whoever starts first
creates it with the final shape.

The indexer loads the embedding model (sentence-transformers/all-MiniLM-L6-v2 via DJL,
~90 MB) on first use and caches it under `~/.djl.ai`. To skip the model in a quick
smoke run, start it with the deterministic embedder:

```bash
java -jar indexer-service/target/indexer-service-0.1.0-SNAPSHOT.jar --docmind.embedder=deterministic
```

## 3. Create documents

```bash
curl -X POST localhost:8081/api/documents \
  -H 'Content-Type: application/json' \
  -d '{"title":"Vector databases","body":"A vector database stores embedding vectors and answers nearest-neighbor queries. Embeddings turn text into points in a high-dimensional space so that similar meanings sit close together. Cosine similarity compares the angle between vectors. Indexes such as HNSW make approximate search fast over millions of vectors."}'
```

Response (document echoed back with its id):

```json
{"id":"71dcf7f0-1a46-49d8-9cdb-9051f11cc0da","title":"Vector databases","body":"A vector database stores ...","createdAt":"2026-11-29T06:17:05Z"}
```

## 4. Watch the indexer

Within a second or two per document the indexer logs one line per event:

```
INFO ... DocumentCreatedListener : Indexed document 71dcf7f0-... into 1 chunks
INFO ... DocumentCreatedListener : Indexed document c99f1be0-... into 3 chunks
```

(~500-char chunks; a ~1,400-char trip journal produced 3.)

## 5. Verify the vectors

```sql
SELECT count(*), count(embedding) FROM chunks;
--  6 | 6
```

Every chunk has a 384-dimensional embedding. A semantic sanity check, ranking all
chunks by cosine distance to the "Vector databases" chunk:

```sql
SELECT left(c.content, 52) AS chunk,
       round((c.embedding <=> q.embedding)::numeric, 4) AS cosine_dist
FROM chunks c,
     (SELECT embedding FROM chunks
      WHERE document_id = '71dcf7f0-1a46-49d8-9cdb-9051f11cc0da' AND chunk_index = 0) q
ORDER BY c.embedding <=> q.embedding;
```

Observed ranking (Kafka note closest after the chunk itself, travel notes farthest):

```
 A vector database stores embedding vectors and answe | 0.0000
 Kafka is a distributed event log. Producers write re | 0.9160
 A sourdough starter is a culture of wild yeast and l | 0.9622
 Rained all evening. Day seven: Nara day trip - the d | 1.0004
 Day one in Tokyo: landed at Haneda, took the monorai | 1.0229
 Day three: day trip to Nikko. The Toshogu shrine car | 1.1072
```

## 6. The same searches in a browser

With both services up, open `http://localhost:8081/`. api-service serves that page from its
static resources, and the page calls the endpoints above (`POST /api/search`, `GET /api/stats`,
`POST /api/documents`) with relative URLs. There is nothing to install: the CSS and JavaScript
are inline in that one file.

## What the first run surfaced (both fixed on Day 12)

1. **Body column too small.** `Document.body` mapped to `varchar(255)`, so any real
   note failed the insert with a 500 (`value too long for type character varying(255)`).
   Fixed by mapping `body` as `TEXT` and `title` as `varchar(200)`, matching the
   request validation (`@Size(max = 50_000)` / 200). Unit tests never saw this because
   they mock the repository; only a real database did.
2. **Topic partition race on fresh brokers.** Only the api-service declared the topic.
   When the indexer started first, its consumer metadata fetch auto-created the topic
   with the broker default of one partition; the api-service then bumped it to three,
   but the already-running consumer did not see the new partitions until its metadata
   refresh (`metadata.max.age.ms`, 5 minutes by default), stalling indexing of any key
   hashing to the new partitions. Both services now declare the topic, so the first
   service up creates it with the final shape.
