package com.docmind.api;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Runs the retrieval evaluation against the real pipeline: chunk each note, embed the chunks
 * with all-MiniLM-L6-v2 through DJL, rank by cosine, and compare that ranking with the
 * word-overlap baseline keyword mode uses. Skipped by {@code mvn verify} (surefire only runs
 * {@code *Test}); run on demand with:
 *
 * <pre>mvn -pl api-service -Dtest=RetrievalEvalIT test</pre>
 *
 * The first run downloads the model (~90 MB, cached under ~/.djl.ai). It prints one line per
 * query with the position of the note that answers it under both rankers, then the aggregate.
 */
class RetrievalEvalIT {

    @Test
    void semanticRankingFindsParaphrasesTheWordBaselineMisses() {
        List<RetrievalEval.Note> notes = RetrievalEval.corpus();
        List<RetrievalEval.Chunk> chunks = RetrievalEval.chunks(notes);
        List<RetrievalEval.Query> queries = RetrievalEval.goldenQueries();

        RetrievalEval.Report lexical = RetrievalEval.evaluate("lexical", queries,
                RetrievalEval.lexicalRanker(chunks));

        RetrievalEval.Report semantic;
        List<List<String>> semanticRankings = new ArrayList<>();
        try (DjlEmbedder embedder = new DjlEmbedder()) {
            Map<RetrievalEval.Chunk, float[]> vectors = new IdentityHashMap<>();
            for (RetrievalEval.Chunk chunk : chunks) {
                vectors.put(chunk, embedder.embed(chunk.text()));
            }
            RetrievalEval.Ranker semanticRanker = query -> {
                float[] queryVector = embedder.embed(query);
                return RetrievalEval.rankByScore(chunks,
                        chunk -> cosine(queryVector, vectors.get(chunk)), false);
            };
            for (RetrievalEval.Query query : queries) {
                semanticRankings.add(semanticRanker.rank(query.text()));
            }
            semantic = RetrievalEval.evaluate("semantic", queries, semanticRanker);
        }

        System.out.println();
        System.out.println("DocMind retrieval evaluation - " + notes.size() + " notes, "
                + chunks.size() + " chunks, " + queries.size() + " queries");
        System.out.println();
        System.out.println(String.format(Locale.ROOT, "%-58s %8s %8s", "query", "semantic", "lexical"));
        for (int i = 0; i < queries.size(); i++) {
            RetrievalEval.Query query = queries.get(i);
            int semanticRank = RetrievalEval.rankOfFirstRelevant(semanticRankings.get(i),
                    query.relevantTitles());
            int lexicalRank = RetrievalEval.rankOfFirstRelevant(
                    RetrievalEval.lexicalRanker(chunks).rank(query.text()), query.relevantTitles());
            System.out.println(String.format(Locale.ROOT, "%-58s %8s %8s", clip(query.text(), 58),
                    semanticRank == 0 ? "miss" : "#" + semanticRank,
                    lexicalRank == 0 ? "miss" : "#" + lexicalRank));
        }
        System.out.println();
        System.out.println(semantic.line());
        System.out.println(lexical.line());
        System.out.println();

        assertTrue(semantic.recall3() >= 0.8,
                "the real pipeline should find the answering note in the top 3 for most queries, "
                        + "got " + semantic.line());
        assertTrue(semantic.recall5() >= 0.9, "and nearly always within five: " + semantic.line());
        assertTrue(semantic.recall3() > lexical.recall3(),
                "embeddings have to beat word overlap on a set built to contain paraphrases");
        assertTrue(semantic.mrr() > lexical.mrr(), "and rank the right note higher");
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
