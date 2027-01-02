# docmind

Semantic document search in Java: upload notes and documents, then search them by meaning, not keywords - or blend in exact words with hybrid search when they matter. All AI runs locally on CPU - no paid APIs, no keys, works offline.

Two Spring Boot services:

- **api-service** - REST API: document CRUD, chunking, and the search endpoint (title, tag and keyword filters, paging, optional hybrid ranking). Publishes `document-created` events to Kafka and queries pgvector for nearest chunks.
- **indexer-service** - consumes `document-created` events and computes sentence embeddings locally with Deep Java Library (sentence-transformers/all-MiniLM-L6-v2, ONNX Runtime), storing vectors in PostgreSQL/pgvector.

## Status

Day 42: a cold start that waits. `docker compose up` used to start both services as soon as the
Postgres and Kafka containers existed, so the first thing a fresh stack logged was a connection
refused and a retry. The compose file now says when the infrastructure is actually ready - Postgres
by `pg_isready`, Kafka by asking the broker for its API versions once - and both services declare
`depends_on` with `condition: service_healthy`, so they start after it, not alongside it. Each
service also has a healthcheck of its own, a port probe rather than an HTTP call because the JRE
base image ships no curl or wget, so `docker compose up --wait` has something to wait for. A test
reads the file as data and fails if a dependency goes back to a plain list or loses its healthcheck,
which is the shape that would silently reintroduce the retry. The compose file has not been run
here - there is no Docker in this environment - so what is verified is that it parses, that the
conditions are declared and that the probes are the ones written; not that the containers come up.
263 tests in `mvn verify`.

Day 41: an event that outlives its document. Yesterday's fix removed a document's chunks when it is
deleted, but a `document-created` event already in the topic when the delete happens would still be
processed: the indexer never asked whether the document was there, so it would chunk, embed and
store rows for a document search can never return, and the delete had already run, so nothing would
ever remove them again. The indexer now asks the shared `documents` table before spending an
embedding pass on an event and skips it, logging which document and why; and the insert itself
carries the same condition (`INSERT ... SELECT ... WHERE EXISTS (SELECT 1 FROM documents ...)`), so a
delete landing between the question and the write cannot put rows back either. That makes the guard
one statement rather than a check-then-act pair with a window in the middle. The indexer reads
`documents`, a table the api-service owns through Hibernate - both services already share this
schema, and the indexer already writes rows keyed by a document id - so the coupling is stated
rather than new. Covered by tests of the skip (no chunk writes, no embedding call), the conditional
insert, and the existence query; the Kafka pipeline test now answers the question explicitly.
259 tests in `mvn verify`.

Day 40: a delete that left the index behind. Reading the schema for yesterday's document view turned
up a real defect: `chunks.document_id` has no foreign key to `documents` - Hibernate creates that
table, so the constraint cannot live in `db/init.sql`, which runs before the application has ever
started - and deleting a document removed only the document row. The chunks stayed, with their
embeddings and keywords. Search never showed them, because the query joins documents, but they sat
in the table forever and `/api/stats` counted them straight from `chunks`, so deleting every document
left a page reporting "0 documents, 40 chunks". Deleting a document now removes its chunks in the
same transaction, `/api/stats` counts only chunks whose document still exists, and a test pins each
half: the delete path calls the cleanup, and the stats statement joins documents. An existing
database can be cleaned up once with
`DELETE FROM chunks c WHERE NOT EXISTS (SELECT 1 FROM documents d WHERE d.id = c.document_id);`.
Neither statement has been run against a real PostgreSQL here - same gap as every SQL change since
Day 17 - so what is proven is the shape of the statements and the paths that issue them, not their
effect on rows. 257 tests in `mvn verify`.

Day 39: a document view in the page. The demo page now lists the documents and opens one: its tags
and creation time, its indexing progress in the words the API uses ("2 of 3 chunks embedded - still
indexing" or "ready to search"), the body, and every chunk with its length, whether it carries an
embedding and the keywords the indexer gave it. A Reindex button republishes the document-created
event and the page reports what the endpoint reports - that the request was taken, not that the
chunks are ready. That is the state a document that failed to index shows, and until now the page
had no way to show it at all. Nothing new on the server: the list, the single read, the chunk
listing and the reindex endpoint all already existed. Checked in a browser against a stub API: the
list loads, opening a document shows its three chunks with one unembedded, and the reindex answer
appears under it. The page test pins the calls, the progress fields and the escaping. 256 tests in
`mvn verify`.

Day 38: "more like this" in the page. Every hit now has a button that asks the related-chunks
endpoint for the chunks nearest to that hit's own embedding and shows them in place, with their
titles, chunk numbers, scores and text; the button toggles to "Hide related", and an unindexed
chunk or an empty neighbourhood says so instead of failing silently. It is the existing
`GET /api/documents/{id}/chunks/{index}/related` endpoint, so nothing new on the server: the page
just stops hiding a capability that was already there. Related hits carry no snippet (there is no
query for one to match), which is why they show their text rather than a highlighted sentence.
Checked in a browser against a stub API: the first hit expands, the second stays closed, and the
label flips. The page test pins the call, the encoding of the chunk index and the escaping of the
returned text. 255 tests in `mvn verify`.

Day 37: paging on the demo page. The page moves through a ranking instead of showing the first five
hits and stopping: Previous and Next step by the page size, the page number is the offset over the
limit, Previous is disabled on the first page and Next when a page comes back short. The rule that
matters is that a page number cannot outlive the search it belongs to - a new query, a changed mode,
limit or filter, and a facet click all reset the offset, so a tag clicked on page three lands on page
one of the narrowed search instead of asking for a filtered page three. Changing the page size resets
the page too, because page three of five is not page three of twenty. Verified in a browser against a
stub API that records every request: search, Next (offset 5), facet click (offset 0 with the tag),
page size 10 (offset 0), Next again (offset 10). The page test pins the structure that makes that
true - only the page stepper keeps the offset - since a static page has no JVM in CI to run its
JavaScript. 254 tests in `mvn verify`.

Day 36: tag facets. `POST /api/search` takes `facets` (default false) and the answer then carries
`facets`: every document tag in the candidate window with the number of distinct documents behind
it, biggest first, capped at ten. They are counted from the rows the search already fetched - the
same rows the hits come from - so a facet cannot disagree with the page it arrives with, and they
cost no second query. That is the trade, and it is the honest limit: the counts cover the candidate
window (up to 500 chunks, or four times the page for a plain semantic search), not the whole index.
Hits now also carry the document's own `tags` next to the chunk's `keywords`, which is what a tag
filter matched on and what the counts are made of. The demo page asks for facets and turns them
into chips: click one and the same search narrows by that tag. The test that matters runs the
search, then runs it again with each facet's tag, and asserts the two agree - same filter, same
rows, so a count cannot drift away from the hits. 253 tests in `mvn verify`.

Day 35: search latency, reported and measured. `POST /api/search` no longer answers with a bare
array: it answers with `tookMs` and the hits, plus the two halves worth separating - `embeddingMs`
for the query embedding and `queryMs` for the database query - because the local model is the
expensive part and the query is the part that grows with the index. The same three numbers are
Micrometer timers (`docmind.search.latency`, `docmind.search.embedding.latency`,
`docmind.search.query.latency`) next to the per-call `docmind.embedding.latency` that already
existed. Measured on 15 queries over the evaluation corpus, 100 samples each, warm: median 3.27 ms
and 3.54 ms in two runs, of which the embedding is 3.12 ms and 3.38 ms - about 95% - with the
stubbed database query at 0.013 ms and the rest in ranking and snippets. The same work without the
service around it (embed and rank only) took 3.14 ms and 3.39 ms, so snippets, paging and the
timers together cost about 0.13 ms. The response shape changed, so the demo page, its test and
every README example moved with it in the same commit. 244 tests in `mvn verify`.

Day 34: a corpus that can be confused. The evaluation gained two notes that compete with existing
ones - a medical "Annual health check" that sits close in meaning to a question about service
health, and a second coffee note, an espresso machine, next to the pour-over one - plus three
queries written to trip a ranking up. With those in place the hybrid blend separates from plain
cosine for the first time: on "which endpoint reports that the database is down?" cosine alone
ranks the medical note first, because it reads the question as a diagnosis, and the blend puts the
actuator note back on top because the query's words are in it. Over 14 notes and 15 queries that is
recall@1 0.87 for the blend against 0.80 for cosine alone, MRR 0.917 against 0.883, both 0.93
within three and 1.00 within five, with the word-overlap baseline at 0.60. So the blend beats
semantic alone on this set, by one query, and only because that query is one where the exact words
and the meaning genuinely disagree. The CI-runnable part pins the baseline's numbers; the run that
needs the model stays opt-in. 239 tests in `mvn verify`.

Day 33: hybrid in the evaluation, and one blend instead of two. The 0.5 cosine / 0.5 word
overlap blend moved out of `SearchService` into `HybridScore`, so the retrieval evaluation scores
candidates with the formula the service ships instead of a copy of it, and the evaluation now
reports a third ranker next to semantic and keyword. On the 12-note corpus the blend ties plain
cosine exactly - recall@1 0.85, recall@3 0.92, recall@5 1.00, MRR 0.904, and no query changes
position - because every note is a single chunk and the note that holds the query's words is also
the nearest in embedding space. That is a real result, not a rounding: this corpus contains no
chunk that sits far from the query in embedding space while holding its exact words, which is the
case the lexical half exists for. A unit test covers that arithmetic directly, where a 0.50-cosine
full word match does outrank a 0.60-cosine chunk sharing no word. Covered by tests of the blend,
the hybrid ranker over fixed scores, and the three-way report. 239 tests in `mvn verify`.

Day 32: a retrieval evaluation. A fixed corpus of 12 notes and 13 queries now measures the
ranking instead of leaving it to taste. The harness chunks each note with `TextChunker`, ranks
the chunks by cosine against the query embedding and reports recall@1/3/5 and mean reciprocal
rank, next to the same numbers for the word-overlap baseline keyword mode uses. Five of the
queries are phrased the way a person asks and share no content word with the note that answers
them. With all-MiniLM-L6-v2 on CPU here, the pipeline scored recall@1 0.85, recall@3 0.92,
recall@5 1.00 and MRR 0.904, against the baseline's 0.62 at every cut-off and MRR 0.615: the
baseline answers every query that reuses the note's own words and misses all five paraphrases,
which the embeddings rank first, second and fourth. The metric arithmetic and the baseline's
documented numbers run in `mvn verify`; the run that needs the model is opt-in
(`mvn -pl api-service -Dtest=RetrievalEvalIT test`) because it downloads it. Like the SQL, this
was measured on in-memory chunk ranking that mirrors the search query, not against pgvector,
which is not available here. 235 tests in `mvn verify`.

Day 31: a demo page. api-service now serves a small page at `http://localhost:8081/`
(`api-service/src/main/resources/static/index.html`): a search box with the three modes, the
result limit, the one-hit-per-document and explain switches, the title/tag/keyword filters and
the index counts from `/api/stats`. Hits show the snippet with its matched words marked, the
stored keywords, both score components and the explanation when it was asked for, and a second
form adds a document and reports its id. It is one file with inline CSS and JavaScript - no
build step, no framework, no CDN - and it calls the same relative endpoints `curl` does, so it
works on a machine with no internet. Document text is escaped before it is rendered and only
the snippet's matched words are wrapped, so a note containing markup cannot inject into the
page. Covered by a test that the file sits on the classpath where Spring Boot's static handler
looks, that it calls the documented endpoints, and that it loads nothing from outside the
service. The page itself was rendered in headless Chrome against stub API responses to check
the layout and both states (hits and no hits); it has not been exercised against the running
stack here, since this environment has no PostgreSQL or Kafka. 225 tests in `mvn verify`.

Day 30: index stats. `GET /api/stats` answers four counts in one statement: documents, chunks,
embedded chunks and chunks carrying keyword tags, with the document total taken from a scalar
subquery so an empty table still answers a row of zeros. It is the smoke check after indexing
and the number a README can quote instead of describing. Covered by tests of the single query,
its mapping and the empty case. 220 tests in `mvn verify`.

Day 29: search explanations. `POST /api/search` takes `explain` (default false), and each hit
then carries `explanation` with two lists: `matchedTerms`, the query's content words the chunk
text actually contains, and `keywordsMatched`, the ones that also appear among the chunk's
stored keyword tags. Both are computed from data the hit already carries, so an explanation
costs no extra query, and it makes a ranking checkable: a hit high on cosine with no matched
terms is a semantic match, one holding every term is a literal match. Off by default, so
ordinary responses are unchanged. Covered by tests of both lists, the off-by-default case and
the JSON payload. 216 tests in `mvn verify`.

Day 28: indexed keyword search. Keyword mode no longer scans the chunks table: `db/init.sql`
adds a stored `content_tsv` column that PostgreSQL generates from the chunk text, plus a GIN
index, and the query asks `c.content_tsv @@ plainto_tsquery('english', ?)` for each term. Two
consequences worth knowing: matching now uses English stemming, so "consumers" also finds
"consumer", and the in-memory scorer still ranks the candidates, so a chunk that only matched
through stemming sits behind every chunk holding the query's own words. The generated column
cannot drift from `content`, and re-running `db/init.sql` upgrades an existing database.
Covered by the updated SQL-contract test: the tsvector match, the bound terms, no embedding
requirement and no ordering in SQL. Like the rest of the SQL from Day 17 on, it has not been
run against a live PostgreSQL here. 212 tests in `mvn verify`.

Day 27: one hit per document. `POST /api/search` takes `groupByDocument` (default false):
when it is set, the ranking is collapsed to the best chunk of each document before paging, so
a page holds distinct documents instead of five chunks of the same note. It works in all
three modes - semantic, which then fetches a wider candidate window instead of letting SQL
page, plus hybrid and keyword - and the offset is applied after the collapse, so page 2 is
page 2 of the grouped list. Covered by tests of the collapse, the order it keeps, paging
after grouping, the flag default, and all three modes. 212 tests in `mvn verify`.

Day 26: indexing progress on a single document. `GET /api/documents/{id}` now carries
`indexing`: `chunks`, `embeddedChunks` and `ready`, which is true when there is at least one
chunk and every chunk is embedded. One aggregate query produces the counts, and it is what
makes a reindex observable: ask for a reindex, then read the document. The list endpoint
leaves the field out on purpose, because it would cost one count query per document, so it
is null there. Covered by tests of the count query and its mapping, the ready rule, the
service path that attaches the counts, and the controller payload for both get and list.
208 tests in `mvn verify`.

Day 25: keyword search mode. `POST /api/search` takes `mode`: `semantic` (the default, cosine
similarity), `hybrid`, or `keyword`. Keyword mode skips the embedding entirely and ranks chunks
by the share of the query's content words they contain, so a document that has not been
indexed yet is still searchable. The SQL side matches any of the terms with a
case-insensitive substring test and no embedding filter, the ranking happens in Java with the
same whole-word scorer hybrid search uses, and the page is taken after ranking. `hybrid: true`
keeps working as a shortcut for `mode: "hybrid"`; an explicit `mode` wins, and an unknown
mode is a 400 naming the field. A query with no content words left after stopword removal
matches nothing rather than everything. The substring match has no index behind it: at this
size that is a scan over the chunks table, and a tsvector/GIN index is the next step if it
matters. Covered by tests of the mode resolution, the keyword SQL contract (any-term match,
no embedding requirement, no ordering in SQL), ranking and paging, and the empty-term case.
200 tests in `mvn verify`.

Day 24: reindex endpoint. `POST /api/documents/{documentId}/reindex` republishes the
document-created event, so a document whose indexing failed (broker down, indexer restarted
mid-batch) can be retried without deleting and recreating it. Indexing is idempotent on
(document id, chunk index), so a repeat rewrites the same rows instead of duplicating them.
The answer is 202 with `{"documentId": "...", "status": "requested"}`: publishing is
fire-and-forget and the work happens in the indexer-service, so the API does not claim the
chunks are ready. An unknown document is 404 `document_not_found`. Covered by service and
controller tests. 191 tests in `mvn verify`.

Day 23: chunk listing. `GET /api/documents/{documentId}/chunks` returns a document's chunks in
order, each with its index, a 160-character preview cut at a word boundary, the character
length, the keyword tags the indexer extracted, and whether the embedding exists yet. It is
how a client finds the chunk index that the "more like this" endpoint needs. An unknown
document answers 404 `document_not_found`; a known document that has not been indexed yet
answers an empty list. Covered by unit tests of the preview rules, the SQL contract and row
mapping, the service's 404 path, and a controller slice test. 187 tests in `mvn verify`.

Day 22: "more like this". `GET /api/documents/{documentId}/chunks/{chunkIndex}/related?limit=5`
returns the chunks nearest to one stored chunk by its own embedding, with the anchor chunk
left out, so related material can be followed without writing a query. The lookup reads the
chunk's vector back from `chunks.embedding` as text, parses it, and runs the same cosine
query with the anchor excluded. A chunk that is missing or not yet embedded answers 404
`chunk_not_indexed`; a bad `limit` or a negative chunk index answers 400 naming the field.
Related hits carry no snippet, because there is no query text for one to match. Covered by
SQL-contract and vector-parsing unit tests, service tests for the embedding lookup and the
missing-chunk case, and a controller slice test over the 200, 404 and 400 paths. 172 tests
in `mvn verify`.

Day 21: snippets. Every search hit now carries a `snippet`: the sentence of the chunk that
covers most of the query's content words, plus the words it matched, so a result can be
scanned instead of read in full. Extractive and deterministic, no model involved: sentences
are split on `.`/`!`/`?` or a line break, scored by the share of query terms they contain
(the same whole-word test hybrid search uses), the earliest sentence wins a tie, a chunk
where nothing matches falls back to its first sentence, and anything longer than 240
characters is cut at a word boundary with an ellipsis. The matched words come back as plain
text in `snippet.terms` rather than as markup, so the caller decides how to mark them. It
applies to semantic and hybrid hits alike. Covered by unit tests of sentence splitting, term
coverage, the tie-break, the fallback, truncation and the empty case, plus service and
controller tests. 161 tests in `mvn verify`.

Day 20: keyword filter on search. `POST /api/search` takes `keywords` (up to 10, matched
case-insensitively, any-of): a hit must come from a chunk whose stored extractive keywords
overlap the list, so this narrows at chunk level where `tags` narrows at document level. The
query binds the list as a Postgres text-array literal and asks `c.keywords && ?::text[]`, and
`db/init.sql` adds a GIN index on `chunks.keywords` so that check does not scan the table. It
applies in both semantic and hybrid mode. Covered by unit tests of the request normalization,
the SQL contract and the array-literal quoting/escaping, plus new `SearchRankingIT` cases that
filter real pgvector rows: chunk-level narrowing inside one document, any-of matching, and an
empty result for an unknown keyword. That IT is opt-in and has not been run here (no local
PostgreSQL). 150 tests in `mvn verify`.

Day 19: hybrid search. `POST /api/search` now takes `hybrid: true`, which stops treating cosine
similarity as the final answer: the vector query only fetches a candidate window of 4 x
(offset + limit) chunks (capped at 500), every candidate is rescored as
`0.5 * cosine + 0.5 * word overlap`, and the page is taken from that reranked order. The
lexical half is the share of the query's content words (3+ characters, English stopwords
removed) that appear as whole words in the chunk - computed in memory, no model and no text
index. Hits also return the chunk's stored `keywords` and both components (`vectorScore`,
`lexicalScore`) next to the ranked `score`, so a hit's position is explainable rather than
opaque. Covered by unit tests of the scorer (whole-word matching, stopwords, partial overlap),
the blend, the candidate window and the offset-after-reranking rule, the SQL contract and the
controller payload, plus a new `SearchRankingIT` case that reranks real pgvector hits; that IT
is opt-in like the others and has not been run here (no local PostgreSQL). 144 tests in
`mvn verify`.

Day 18: architecture diagram. `docs/architecture.md` now has a Mermaid diagram (rendered by GitHub) of the document, indexing and search flows, and its notes were corrected to match the code: the indexer-service, not the api-service, chunks, embeds and tags. No code changed; that closed the first three-week roadmap.

Day 17: extractive keyword tagging. After embedding a document's chunks, the indexer-service runs a `KeywordExtractor` over each chunk (lowercased words of 3+ characters, English stopwords removed, ranked by frequency with ties in first-occurrence order, top 5, no model involved) and stores them in a new `chunks.keywords` text-array column (`db/init.sql` adds it with `ADD COLUMN IF NOT EXISTS`, so existing databases upgrade by re-running that statement). Covered by unit tests of the extractor, the array-literal/size checks in `ChunkStore`, and the indexing flow with a mocked store; the new UPDATE statement has not yet been exercised against a live PostgreSQL (Day 19 returns the stored keywords with search hits). 131 tests in `mvn verify`.

Day 16: observability. Both services expose Spring Boot Actuator health and metrics (`/actuator/health`, `/actuator/metrics`; the indexer gained a web layer for this, so its 8082 port now serves something). Every embedding computation is timed: a `TimedEmbedder` decorator wraps the chosen embedder in both services and records one sample per call (or per batch) under the `docmind.embedding.latency` metric. Verified live on api-service: health reports PostgreSQL up, and one `POST /api/search` moved the metric to count 1. 125 tests in `mvn verify`.

Day 15: search filters and pagination. Documents carry user-assigned tags (up to 20 per document, 50 chars each, trimmed/lowercased/de-duplicated on save, stored one row per tag in `document_tags`) accepted and returned by the documents API. `POST /api/search` takes optional `titleContains` (case-insensitive substring on the document title; LIKE wildcards in the filter match literally), `tags` (a document qualifies when it carries at least one of the listed tags) and `offset`, which with `limit` pages through the ranking. Covered by SQL-contract unit tests plus new `SearchRankingIT` cases that verify title filtering, tag filtering and offset pagination against real pgvector (6 tests). 115 tests in `mvn verify`.

Day 14: document CRUD with validation and uniform API errors, a sentence-aware text chunker, the pgvector chunks schema with an idempotent chunk store, Docker images built in CI, the `Embedder` abstraction with two implementations (a deterministic hashing embedder for tests and local development, and `DjlEmbedder`, a real local model - sentence-transformers/all-MiniLM-L6-v2 on ONNX Runtime via DJL, mean pooling, L2-normalized, 384 dimensions), and the event pipeline: creating a document publishes a JSON `DocumentCreatedEvent` to the `docmind.document-created` Kafka topic (declared by both services, keyed by document id; a broker outage is logged but never fails the request). The indexer-service consumes that event, chunks the body, embeds each chunk and stores the vectors in pgvector; chunk ids are derived from document id and index, so redelivered events do not duplicate rows. Semantic search is live: `POST /api/search` embeds the query with the same local model and asks pgvector for the nearest chunk embeddings by cosine distance, returning ranked hits with document titles, chunk content and similarity scores. Verified end to end against real PostgreSQL/pgvector and Kafka with the real model: the query "how do consumers read events?" ranks the Kafka note first (score 0.39 vs 0.11 for the next), and "why is my bread dense" finds the sourdough note (0.29) with no keyword overlap to speak of (see `docs/end-to-end-run.md` for the pipeline walkthrough). The Kafka path is covered by an EmbeddedKafka integration test, search ranking by two layers of tests - SQL-contract unit tests in `mvn verify`, and `SearchRankingIT` against real pgvector with fixture vectors of known cosine geometry (`mvn -pl api-service -Dtest=SearchRankingIT test`; it creates its own `docmind_it` database and skips itself when no PostgreSQL is reachable) - and the model by an opt-in integration test (`mvn -pl indexer-service -Dtest=DjlEmbedderIT test`); it downloads ~90 MB on first run and caches under `~/.djl.ai`.

## Stack

Java 17, Spring Boot 3, Spring Data JPA + JdbcTemplate, PostgreSQL 16 with pgvector, Apache Kafka, Deep Java Library (ONNX Runtime), JUnit 5, Mockito, Docker Compose, GitHub Actions.

## Why local AI?

Embeddings are computed in-process. No API keys, no usage cost, and the model can be swapped for any ONNX-exported sentence transformer behind the `Embedder` interface.

## Run locally

```bash
docker compose up -d --wait postgres kafka   # infrastructure only, and wait until it is ready
mvn -pl indexer-service spring-boot:run
mvn -pl api-service spring-boot:run
```

Or run the whole stack as containers:

```bash
docker compose up --build             # postgres, kafka, api-service (8081), indexer-service (8082)
```

## Try it

```bash
curl -X POST localhost:8081/api/documents \
  -H 'Content-Type: application/json' \
  -d '{"title":"Kafka notes","body":"Kafka is a distributed event log. Producers write records to topics and consumers read them at their own pace.","tags":["kafka","ai"]}'

curl -X POST localhost:8081/api/search \
  -H 'Content-Type: application/json' \
  -d '{"query":"how do consumers read events?","limit":5}'

# hybrid: meaning blended with exact words (0.5 * cosine + 0.5 * word overlap):
curl -X POST localhost:8081/api/search \
  -H 'Content-Type: application/json' \
  -d '{"query":"how do consumers read events?","limit":5,"hybrid":true}'

# only chunks the indexer tagged with these keywords (any of them):
curl -X POST localhost:8081/api/search \
  -H 'Content-Type: application/json' \
  -d '{"query":"how do consumers read events?","limit":5,"keywords":["kafka","events"]}'

# narrowed by filters and paged:
curl -X POST localhost:8081/api/search \
  -H 'Content-Type: application/json' \
  -d '{"query":"how do consumers read events?","limit":5,"offset":5,"titleContains":"notes","tags":["kafka"]}'

# the answer carries tookMs next to the hits, split into embeddingMs and queryMs:
curl -s -X POST localhost:8081/api/search \
  -H 'Content-Type: application/json' \
  -d '{"query":"how do consumers read events?"}' | jq '{tookMs, embeddingMs, queryMs}'

# every hit carries snippet.text (the best sentence) and snippet.terms (the query words in it):
curl -s -X POST localhost:8081/api/search \
  -H 'Content-Type: application/json' \
  -d '{"query":"how do consumers read events?"}' | jq '.hits[0].snippet'

# ask each hit why it matched (query words in the chunk text and in its keyword tags):
curl -X POST localhost:8081/api/search \
  -H 'Content-Type: application/json' \
  -d '{"query":"how do consumers read events?","limit":5,"explain":true}'

# one row per document instead of several chunks of the same one:
curl -X POST localhost:8081/api/search \
  -H 'Content-Type: application/json' \
  -d '{"query":"how do consumers read events?","limit":5,"groupByDocument":true}'

# keyword mode: rank by exact words, no embedding needed (works before indexing finishes)
curl -X POST localhost:8081/api/search \
  -H 'Content-Type: application/json' \
  -d '{"query":"how do consumers read events?","mode":"keyword"}'

# tag facets: every document tag in the candidate window with its document count
curl -s -X POST localhost:8081/api/search \
  -H 'Content-Type: application/json' \
  -d '{"query":"how do consumers read events?","facets":true}' | jq '.facets'

# how much is in the index: documents, chunks, embedded chunks, keyword-tagged chunks
curl localhost:8081/api/stats

# one document with its indexing progress (chunks, embeddedChunks, ready):
curl localhost:8081/api/documents/<document-id>

# retry indexing for one document: republishes the document-created event
curl -X POST localhost:8081/api/documents/<document-id>/reindex

# what a document was split into: index, preview, keywords and whether it is embedded yet
curl localhost:8081/api/documents/<document-id>/chunks

# more like this: the chunks nearest to one stored chunk (use a document id from the list above)
curl "localhost:8081/api/documents/<document-id>/chunks/0/related?limit=5"

# health and the embedding latency metric:
curl localhost:8081/actuator/health
curl localhost:8081/actuator/metrics/docmind.embedding.latency
```

## Demo page

api-service serves a page at `http://localhost:8081/` - the searches above with a form instead
of `curl`, plus the index counts and a box to add a document:

![DocMind demo page](docs/demo-page.png)

It is one file (`api-service/src/main/resources/static/index.html`) with inline CSS and
JavaScript: no build step, no framework, no CDN, so it works offline. The page pages through the
ranking, asks for tag facets and turns them into chips you can click to narrow the search, every hit
can open the chunks nearest to it, and the documents panel opens one document with its indexing
progress and chunks:

![Document view](docs/document-view.png) Document text is escaped
before it is rendered. The screenshot was taken by rendering the page in headless Chrome
against stub API responses, because this environment has no PostgreSQL or Kafka; the page has
not been exercised against the running stack.

## Retrieval evaluation

`api-service/src/test/java/com/docmind/api/RetrievalEval.java` holds a fixed corpus (12 notes
from ordinary life) and 13 queries, five of them written the way a person asks and sharing no
content word with the note that answers them. The harness ranks exactly as the service does -
chunk with `TextChunker`, then cosine between the query embedding and each chunk embedding -
and reports recall@1/3/5 and mean reciprocal rank, next to the same queries answered by the
word-overlap baseline keyword mode uses. Ties break on title and chunk index, so a report is
reproducible.

```bash
mvn -pl api-service -Dtest=RetrievalEvalIT test   # downloads the model on first run
```

Measured on 2026-12-25, all-MiniLM-L6-v2 on CPU, 14 notes and 15 queries:

| ranker | recall@1 | recall@3 | recall@5 | MRR |
| --- | --- | --- | --- | --- |
| semantic (cosine) | 0.80 | 0.93 | 1.00 | 0.883 |
| hybrid (0.5 cosine + 0.5 words) | 0.87 | 0.93 | 1.00 | 0.917 |
| lexical (word overlap) | 0.60 | 0.67 | 0.67 | 0.633 |

Two of the notes are there to be confused - the medical check sits close in meaning to a question
about service health, and the espresso note sits beside the pour-over one - and five of the queries
are paraphrases that reuse none of the words of the note that answers them. That is what makes the
comparison mean anything. The baseline answers ten of the fifteen and misses all five paraphrases.
Cosine alone puts the medical note first for "which endpoint reports that the database is down?",
reading it as a diagnosis, while the blend puts the actuator note back on top because the query's
words are in it. The blend scores through `HybridScore`, the same class the service uses.

## Layout

```
api-service/        REST API, chunking, search queries
indexer-service/    Kafka consumer + local embedding inference
docs/architecture.md (diagram), docs/end-to-end-run.md
.github/workflows/  CI: build + test on every push
```

## About this project

Portfolio project built incrementally (one meaningful step per day) with AI pair-programming assistance from an Instinct agent. Learning/portfolio work, not commercial or employment history.
