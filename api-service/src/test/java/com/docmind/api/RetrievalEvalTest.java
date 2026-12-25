package com.docmind.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The evaluation harness itself: the metric arithmetic, and the corpus as a fixed thing. These
 * run with {@code mvn verify}. The comparison that needs the real model is
 * {@code RetrievalEvalIT}, which downloads all-MiniLM-L6-v2 on demand.
 */
class RetrievalEvalTest {

    @Test
    void recallCountsAQueryOnceEvenWithSeveralRelevantNotes() {
        List<List<String>> rankings = List.of(
                List.of("A", "B", "C"),
                List.of("X", "A", "B"),
                List.of("A", "B", "C"));
        List<Set<String>> relevant = List.of(Set.of("A"), Set.of("A", "B"), Set.of("Z"));

        assertEquals(1.0 / 3.0, RetrievalEval.recallAt(rankings, relevant, 1), 1e-9,
                "only the first query has a relevant note in front");
        assertEquals(2.0 / 3.0, RetrievalEval.recallAt(rankings, relevant, 2), 1e-9);
        assertEquals(2.0 / 3.0, RetrievalEval.recallAt(rankings, relevant, 3), 1e-9,
                "the third query's note is never in the ranking");
    }

    @Test
    void recallAtKHandlesShortRankingsAndEmptyInput() {
        List<List<String>> rankings = List.of(List.of("A"), List.of());
        List<Set<String>> relevant = List.of(Set.of("A"), Set.of("A"));

        assertEquals(0.5, RetrievalEval.recallAt(rankings, relevant, 3), 1e-9,
                "a k larger than the ranking is not an error");
        assertEquals(0.0, RetrievalEval.recallAt(List.of(), List.of(), 5));
    }

    @Test
    void reciprocalRankUsesTheFirstRelevantPosition() {
        assertEquals(1, RetrievalEval.rankOfFirstRelevant(List.of("A", "B"), Set.of("A")));
        assertEquals(3, RetrievalEval.rankOfFirstRelevant(List.of("A", "B", "C"), Set.of("C")));
        assertEquals(0, RetrievalEval.rankOfFirstRelevant(List.of("A", "B"), Set.of("Z")));
        assertEquals(0, RetrievalEval.rankOfFirstRelevant(List.of(), Set.of("A")));
    }

    @Test
    void meanReciprocalRankAveragesOverEveryQueryIncludingMisses() {
        List<List<String>> rankings = List.of(
                List.of("A", "B"),   // 1.0
                List.of("B", "A"),   // 0.5
                List.of("B", "C"));  // miss
        List<Set<String>> relevant = List.of(Set.of("A"), Set.of("A"), Set.of("A"));

        assertEquals(1.5 / 3.0, RetrievalEval.meanReciprocalRank(rankings, relevant), 1e-9);
        assertEquals(0.0, RetrievalEval.meanReciprocalRank(List.of(), List.of()));
    }

    @Test
    void tiesAreBrokenSoAReportIsReproducible() {
        List<RetrievalEval.Chunk> chunks = List.of(
                new RetrievalEval.Chunk("Zeta", 0, "nothing here"),
                new RetrievalEval.Chunk("Alpha", 1, "nothing here"),
                new RetrievalEval.Chunk("Alpha", 0, "nothing here"));

        List<String> ranked = RetrievalEval.rankByScore(chunks, chunk -> 0.5, false);

        assertEquals(List.of("Alpha", "Zeta"), ranked, "equal scores sort by title, and a note "
                + "appears once at its best chunk");
    }

    @Test
    void theLexicalRankerDropsChunksWithoutAQueryWord() {
        List<RetrievalEval.Chunk> chunks = List.of(
                new RetrievalEval.Chunk("Match", 0, "consumers read records"),
                new RetrievalEval.Chunk("NoMatch", 0, "sourdough and coffee"));

        RetrievalEval.Ranker ranker = RetrievalEval.lexicalRanker(chunks);

        assertEquals(List.of("Match"), ranker.rank("how do consumers read?"));
        assertEquals(List.of(), ranker.rank("the and of"), "no content words left after stopwords");
    }

    @Test
    void theHybridRankerBlendsTheVectorScoreWithWordOverlap() {
        List<RetrievalEval.Chunk> chunks = List.of(
                new RetrievalEval.Chunk("Semantic", 0, "nothing in common here"),
                new RetrievalEval.Chunk("Lexical", 0, "consumers read records"));
        // The semantic chunk sits closer in embedding space; the lexical one holds the words.
        RetrievalEval.Ranker hybrid = RetrievalEval.hybridRanker(chunks,
                chunk -> chunk.title().equals("Semantic") ? 0.60 : 0.50);

        assertEquals(List.of("Lexical", "Semantic"), hybrid.rank("how do consumers read?"),
                "0.5 * 0.50 + 0.5 * 1.00 beats 0.5 * 0.60 + 0.5 * 0.00, and the blend keeps "
                        + "candidates that share no word at all");
    }

    @Test
    void everyGoldenQueryPointsAtNotesThatExist() {
        Set<String> titles = new HashSet<>();
        RetrievalEval.corpus().forEach(note -> titles.add(note.title()));

        assertEquals(RetrievalEval.corpus().size(), titles.size(), "note titles are unique");
        for (RetrievalEval.Query query : RetrievalEval.goldenQueries()) {
            assertFalse(query.text().isBlank());
            assertFalse(query.relevantTitles().isEmpty(), query.text() + " has no expected note");
            for (String title : query.relevantTitles()) {
                assertTrue(titles.contains(title), query.text() + " points at unknown note: " + title);
            }
        }
    }

    @Test
    void theCorpusIsLargeEnoughToBeDiscriminating() {
        assertTrue(RetrievalEval.corpus().size() >= 10, "a handful of notes proves nothing");
        assertTrue(RetrievalEval.goldenQueries().size() >= 10);
        for (RetrievalEval.Note note : RetrievalEval.corpus()) {
            assertTrue(note.body().length() > 150, note.title() + " is too short to rank");
        }
    }

    @Test
    void someQueriesShareNoWordWithTheirAnswer() {
        List<RetrievalEval.Chunk> chunks = RetrievalEval.chunks(RetrievalEval.corpus());
        long unanswerableByWords = RetrievalEval.goldenQueries().stream()
                .filter(query -> {
                    List<String> ranked = RetrievalEval.lexicalRanker(chunks).rank(query.text());
                    return ranked.stream().noneMatch(query.relevantTitles()::contains);
                })
                .count();

        assertTrue(unanswerableByWords >= 3, "the evaluation has to contain queries a word-overlap "
                + "ranker cannot answer, otherwise it measures nothing about embeddings");
    }

    @Test
    void theLexicalBaselineScoresWhatItScoredBefore() {
        // A documented number, not a target: keyword mode is the baseline the embeddings are
        // measured against, so a change to the scorer or to the corpus has to move this
        // deliberately. 10 of the 15 queries contain a word of the note that answers them, and
        // the five written as paraphrases are missed outright; one of the ten is second rather
        // than first, which is the only reason MRR is not 10/15.
        RetrievalEval.Report lexical = RetrievalEval.evaluate("lexical",
                RetrievalEval.goldenQueries(),
                RetrievalEval.lexicalRanker(RetrievalEval.chunks(RetrievalEval.corpus())));

        assertEquals(15, lexical.queries());
        assertEquals(9.0 / 15.0, lexical.recall1(), 1e-9);
        assertEquals(10.0 / 15.0, lexical.recall3(), 1e-9);
        assertEquals(10.0 / 15.0, lexical.recall5(), 1e-9);
        assertEquals(9.5 / 15.0, lexical.mrr(), 1e-9);
    }
}
