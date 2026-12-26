package com.docmind.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Measures what a search costs and where the time goes: the query embedding, the database
 * query and the total, on the same corpus and the same queries, warm, over many repetitions.
 * Skipped by {@code mvn verify} (surefire only runs {@code *Test}); run on demand with:
 *
 * <pre>mvn -pl api-service -Dtest=SearchLatencyIT test</pre>
 *
 * <p>It prints a before/after pair on identical work: the plain path (embed and rank, no
 * instrumentation) and the service path (the same work plus the timers and the response), so
 * the cost of measuring is visible instead of assumed. The store here is a stub that returns
 * rows immediately, so the query half reads as ~0: this environment has no PostgreSQL, and the
 * SQL time is not something this test can report honestly.
 */
class SearchLatencyIT {

    private static final int WARMUP = 20;
    private static final int SAMPLES = 100;

    @Test
    void reportsWhereTheTimeGoes() {
        List<RetrievalEval.Chunk> chunks = RetrievalEval.chunks(RetrievalEval.corpus());
        List<RetrievalEval.Query> queries = RetrievalEval.goldenQueries();

        try (DjlEmbedder embedder = new DjlEmbedder()) {
            SearchService service = new SearchService(embedder, stubStore(chunks),
                    new SimpleMeterRegistry());

            for (int i = 0; i < WARMUP; i++) {
                service.search(request(queries.get(i % queries.size()).text()));
            }
            double[] took = new double[SAMPLES];
            double[] embedding = new double[SAMPLES];
            double[] query = new double[SAMPLES];
            for (int i = 0; i < SAMPLES; i++) {
                SearchResponse response = service.search(
                        request(queries.get(i % queries.size()).text()));
                took[i] = response.tookMs();
                embedding[i] = response.embeddingMs();
                query[i] = response.queryMs();
                assertFalse(response.hits().isEmpty(), "the stub returns rows");
                assertTrue(response.tookMs() >= response.embeddingMs() - 0.001,
                        "the total cannot be smaller than the embedding it contains");
            }

            // The same embedding and ranking work without the service around it.
            Map<RetrievalEval.Chunk, float[]> vectors = new IdentityHashMap<>();
            for (RetrievalEval.Chunk chunk : chunks) {
                vectors.put(chunk, embedder.embed(chunk.text()));
            }
            for (int i = 0; i < WARMUP; i++) {
                embedder.embed(queries.get(i % queries.size()).text());
            }
            double[] plain = new double[SAMPLES];
            for (int i = 0; i < SAMPLES; i++) {
                String text = queries.get(i % queries.size()).text();
                long start = System.nanoTime();
                float[] vector = embedder.embed(text);
                RetrievalEval.rankByScore(chunks, chunk -> cosine(vector, vectors.get(chunk)), false);
                plain[i] = (System.nanoTime() - start) / 1_000_000.0;
            }

            SearchResponse keyword = service.search(new SearchRequest("consumers read events", 5,
                    null, null, null, null, null, "keyword"));
            assertEquals(0.0, keyword.embeddingMs(), "keyword mode computes no embedding");

            System.out.println();
            System.out.println("DocMind search latency - " + queries.size() + " queries, "
                    + SAMPLES + " samples each, warm, embedding model on CPU");
            System.out.println();
            System.out.println(String.format(Locale.ROOT, "%-28s %8s %8s %8s %8s", "measurement",
                    "median", "p95", "min", "max"));
            print("tookMs (total)", took);
            print("embeddingMs", embedding);
            print("queryMs (stub store)", query);
            print("embed+rank only", plain);
            System.out.println();
            System.out.println(String.format(Locale.ROOT,
                    "service path minus embed+rank only (median): %.3f ms",
                    median(took) - median(plain)));
            System.out.println();
        }
    }

    private static SearchRequest request(String query) {
        return new SearchRequest(query, 5);
    }

    private static void print(String label, double[] values) {
        System.out.println(String.format(Locale.ROOT, "%-28s %8.3f %8.3f %8.3f %8.3f", label,
                median(values), percentile(values, 0.95), Arrays.stream(values).min().orElseThrow(),
                Arrays.stream(values).max().orElseThrow()));
    }

    private static double median(double[] values) {
        return percentile(values, 0.5);
    }

    private static double percentile(double[] values, double fraction) {
        double[] sorted = values.clone();
        Arrays.sort(sorted);
        int index = (int) Math.round(fraction * (sorted.length - 1));
        return sorted[index];
    }

    /**
     * A store that answers from the corpus without touching a database: the SQL time is the one
     * thing this environment cannot measure, so it is stubbed out rather than faked.
     */
    private static SearchStore stubStore(List<RetrievalEval.Chunk> chunks) {
        return new SearchStore(null) {
            @Override
            public List<SearchHit> findNearest(float[] queryVector, int limit, int offset,
                    String titleContains, List<String> tags, List<String> keywords) {
                return rows(chunks, limit, offset);
            }

            @Override
            public List<SearchHit> findByKeywords(List<String> terms, int limit,
                    String titleContains, List<String> tags, List<String> keywords) {
                return rows(chunks, limit, 0);
            }
        };
    }

    private static List<SearchHit> rows(List<RetrievalEval.Chunk> chunks, int limit, int offset) {
        List<SearchHit> rows = new ArrayList<>();
        for (int i = 0; i < chunks.size() && rows.size() < limit; i++) {
            if (i < offset) {
                continue;
            }
            RetrievalEval.Chunk chunk = chunks.get(i);
            double score = 1.0 - (i * 0.01);
            rows.add(new SearchHit(java.util.UUID.randomUUID(), chunk.title(), chunk.index(),
                    chunk.text(), List.of(), score, score, 0.0));
        }
        return rows;
    }

    private static double cosine(float[] a, float[] b) {
        double dot = 0.0;
        double na = 0.0;
        double nb = 0.0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            na += a[i] * a[i];
            nb += b[i] * b[i];
        }
        return na == 0.0 || nb == 0.0 ? 0.0 : dot / (Math.sqrt(na) * Math.sqrt(nb));
    }
}
