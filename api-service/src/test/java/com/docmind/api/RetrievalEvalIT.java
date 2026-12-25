package com.docmind.api;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Runs the retrieval evaluation against the real pipeline: chunk each note, embed the chunks
 * with all-MiniLM-L6-v2 through DJL, then rank three ways - by cosine alone, by the hybrid blend
 * the service ships, and by the word-overlap baseline keyword mode uses. Skipped by
 * {@code mvn verify} (surefire only runs {@code *Test}); run on demand with:
 *
 * <pre>mvn -pl api-service -Dtest=RetrievalEvalIT test</pre>
 *
 * The first run downloads the model (~90 MB, cached under ~/.djl.ai). It prints the position of
 * the answering note per query under each ranker, then the aggregate.
 */
class RetrievalEvalIT {

    @Test
    void embeddingsBeatWordOverlapAndTheBlendKeepsBoth() {
        List<RetrievalEval.Note> notes = RetrievalEval.corpus();
        List<RetrievalEval.Chunk> chunks = RetrievalEval.chunks(notes);
        List<RetrievalEval.Query> queries = RetrievalEval.goldenQueries();

        RetrievalEval.Report lexical = RetrievalEval.evaluate("lexical", queries,
                RetrievalEval.lexicalRanker(chunks));

        RetrievalEval.Report semantic;
        RetrievalEval.Report hybrid;
        try (DjlEmbedder embedder = new DjlEmbedder()) {
            Map<RetrievalEval.Chunk, float[]> chunkVectors = new IdentityHashMap<>();
            for (RetrievalEval.Chunk chunk : chunks) {
                chunkVectors.put(chunk, embedder.embed(chunk.text()));
            }
            Map<String, float[]> queryVectors = new HashMap<>();
            for (RetrievalEval.Query query : queries) {
                queryVectors.put(query.text(), embedder.embed(query.text()));
            }

            RetrievalEval.Ranker semanticRanker = query -> RetrievalEval.rankByScore(chunks,
                    chunk -> cosine(queryVectors.get(query), chunkVectors.get(chunk)), false);
            RetrievalEval.Ranker hybridRanker = query -> RetrievalEval.hybridRanker(chunks,
                    chunk -> cosine(queryVectors.get(query), chunkVectors.get(chunk))).rank(query);

            semantic = RetrievalEval.evaluate("semantic", queries, semanticRanker);
            hybrid = RetrievalEval.evaluate("hybrid", queries, hybridRanker);

            System.out.println();
            System.out.println("DocMind retrieval evaluation - " + notes.size() + " notes, "
                    + chunks.size() + " chunks, " + queries.size() + " queries");
            System.out.println();
            System.out.println(String.format(Locale.ROOT, "%-58s %9s %7s %8s", "query",
                    "semantic", "hybrid", "lexical"));
            for (RetrievalEval.Query query : queries) {
                System.out.println(String.format(Locale.ROOT, "%-58s %9s %7s %8s",
                        clip(query.text(), 58),
                        position(semanticRanker, query),
                        position(hybridRanker, query),
                        position(RetrievalEval.lexicalRanker(chunks), query)));
            }
            System.out.println();
            System.out.println(semantic.line());
            System.out.println(hybrid.line());
            System.out.println(lexical.line());
            System.out.println();
        }

        assertTrue(semantic.recall3() >= 0.8,
                "the real pipeline should find the answering note in the top 3 for most queries, "
                        + "got " + semantic.line());
        assertTrue(semantic.recall5() >= 0.9, "and nearly always within five: " + semantic.line());
        assertTrue(semantic.recall3() > lexical.recall3(),
                "embeddings have to beat word overlap on a set built to contain paraphrases");
        assertTrue(semantic.mrr() > lexical.mrr(), "and rank the right note higher");
        assertTrue(hybrid.recall3() > lexical.recall3(),
                "the blend keeps the vector half, so it cannot fall back to word overlap: "
                        + hybrid.line());
        assertTrue(hybrid.mrr() > lexical.mrr(), "nor rank like it: " + hybrid.line());
        assertTrue(hybrid.recall5() >= 0.9, "the blend keeps the semantic wins too: " + hybrid.line());
        // Measured here at 0.87 recall@1 against 0.80 for cosine alone, and MRR 0.917 against
        // 0.883: the confusable medical note takes the top spot from the actuator note on a
        // query about a service health endpoint, and the blend puts it back because the query's
        // words are in that note. Stated as a floor so a model upgrade cannot fail the build,
        // but a regression shows up in the printed report.
        assertTrue(hybrid.recall1() >= semantic.recall1(),
                "the blend should not lose to cosine alone: " + hybrid.line() + " vs "
                        + semantic.line());
        assertTrue(hybrid.mrr() >= semantic.mrr(),
                "nor rank worse: " + hybrid.line() + " vs " + semantic.line());
    }

    private static String position(RetrievalEval.Ranker ranker, RetrievalEval.Query query) {
        int rank = RetrievalEval.rankOfFirstRelevant(ranker.rank(query.text()), query.relevantTitles());
        return rank == 0 ? "miss" : "#" + rank;
    }

    private static double cosine(float[] a, float[] b) {
        double dot = 0.0;
        double normA = 0.0;
        double normB = 0.0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            normA += a[i] * a[i];
            normB += b[i] * b[i];
        }
        if (normA == 0.0 || normB == 0.0) {
            return 0.0;
        }
        return dot / (Math.sqrt(normA) * Math.sqrt(normB));
    }

    private static String clip(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max - 1) + "\u2026";
    }
}
