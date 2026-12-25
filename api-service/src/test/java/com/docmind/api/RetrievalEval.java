package com.docmind.api;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * A small retrieval evaluation: a fixed corpus of notes, a set of queries with the notes
 * that should answer them, and the metrics that turn a ranking into a number. It is what
 * makes a change to ranking measurable instead of a matter of taste - the same queries run
 * against the real pipeline (chunk, embed, rank by cosine) and against the lexical baseline
 * keyword mode uses (share of the query's words present in the chunk).
 *
 * <p>Queries are written the way someone would ask, not the way the note is written: several
 * share no word with the note that answers them, which is the case a word-overlap baseline
 * cannot serve and the embeddings should. Ties are broken by title and then chunk index, so a
 * report is reproducible run to run (equal scores must not make the numbers wobble).
 *
 * <p>The harness lives in test sources on purpose: it is a measurement, not a feature, and
 * nothing in the service depends on it.
 */
final class RetrievalEval {

    /** One note in the corpus: what a user would have saved. */
    record Note(String title, String body) {
    }

    /** A query and the titles of the notes that would answer it. */
    record Query(String text, Set<String> relevantTitles) {

        Query {
            relevantTitles = Set.copyOf(relevantTitles);
        }

        static Query of(String text, String... titles) {
            return new Query(text, Set.of(titles));
        }
    }

    /** One chunk of one note, as the pipeline would index it. */
    record Chunk(String title, int index, String text) {
    }

    /** Aggregated metrics for one ranker: recall at three cut-offs, plus mean reciprocal rank. */
    record Report(String label, int queries, double recall1, double recall3, double recall5,
            double mrr) {

        /** A one-line summary, e.g. {@code semantic   recall@1 0.70  recall@3 0.90 ...}. */
        String line() {
            return String.format(Locale.ROOT,
                    "%-9s recall@1 %.2f  recall@3 %.2f  recall@5 %.2f  MRR %.3f  (%d queries)",
                    label, recall1, recall3, recall5, mrr, queries);
        }
    }

    /** Turns a query into note titles, best first. */
    interface Ranker {

        List<String> rank(String query);
    }

    private RetrievalEval() {
    }

    /**
     * Fourteen notes from ordinary life: infrastructure, cooking, travel, tooling. Small enough
     * to read, varied enough that a query has to discriminate.
     *
     * <p>Two of them exist to be confused with others. "Annual health check" is a medical note
     * that sits close in meaning to a question about service health, and "Espresso machine" is a
     * second coffee note next to the pour-over one. Without a note that competes on meaning a
     * ranking has nothing to get wrong, and the difference between cosine alone and the hybrid
     * blend cannot show up at all.
     */
    static List<Note> corpus() {
        return List.of(
                new Note("Kafka notes",
                        "Kafka is a distributed event log. Producers append records to topics, and "
                        + "consumers pull them at their own pace, tracking an offset per partition. "
                        + "A consumer group splits the partitions between its members, so adding a "
                        + "reader scales throughput until there are more readers than partitions. "
                        + "Records are kept on disk for a retention window, which means a slow reader "
                        + "does not lose data as long as it catches up in time."),
                new Note("Sourdough starter log",
                        "A starter is a culture of wild yeast and lactic acid bacteria living in a "
                        + "flour and water paste. Feed it twice a day and watch for it to double "
                        + "within four hours. A dense crumb with a tight, gummy interior usually "
                        + "means the dough was under fermented, not that the oven was too cool. "
                        + "Warmer kitchens ferment faster; the same recipe needs less time in July "
                        + "than in January."),
                new Note("pgvector setup",
                        "pgvector adds a vector column type to PostgreSQL and an index for nearest "
                        + "neighbour search. Embeddings are stored as a fixed-length vector, and the "
                        + "cosine distance operator returns the distance between two of them, so an "
                        + "ORDER BY on that operator gives the closest rows. An HNSW index makes the "
                        + "lookup sublinear at the cost of a build step and some recall."),
                new Note("Tokyo, day one",
                        "Landed at Haneda in the late afternoon and took the monorail into the city. "
                        + "Checked in near Shibuya, then walked until the crossing lit up. Dinner was "
                        + "a bowl of tonkotsu ramen from a ticket machine shop under the tracks, "
                        + "standing room only, and it cost less than the coffee at the airport."),
                new Note("Nikko day trip",
                        "An early train out of the city, then a bus up the mountain. The Toshogu "
                        + "shrine is the reason to come: gold leaf, lacquer, and a row of carved "
                        + "monkeys on the stable wall, the three wise ones covering eyes, ears and "
                        + "mouth. Cedar avenue all the way back, and a quiet shrine by the river "
                        + "that almost nobody visits."),
                new Note("Spring Boot actuator",
                        "Adding the actuator starter exposes health and metrics endpoints without "
                        + "writing a controller. Health aggregates the checks it finds on the "
                        + "classpath, so a datasource that cannot connect turns the endpoint red. "
                        + "Metrics are named counters and timers that a scrape can read; a custom "
                        + "timer around an expensive call is usually the first thing worth adding."),
                new Note("Chunking notes",
                        "Long text has to be split before it can be embedded, because a sentence "
                        + "transformer sees a limited window. Splitting on sentence boundaries keeps "
                        + "meaning whole; a fixed character count cuts words in half. Overlapping "
                        + "consecutive chunks by one sentence keeps a fact from falling on a seam "
                        + "between two of them."),
                new Note("Pour-over coffee",
                        "Sixteen grams of coffee to two hundred and fifty grams of water, ground "
                        + "medium. Rinse the filter, then bloom with twice the coffee's weight in "
                        + "water just off the boil and wait forty seconds. Pour in slow circles. If "
                        + "the bed drains in under two minutes the grind is too coarse and the cup "
                        + "will taste thin and sour."),
                new Note("Sleep and focus",
                        "Seven to eight hours is the range where most people stop paying for the "
                        + "shortfall the next day. Caffeine has a half life of about five hours, so "
                        + "a cup at four in the afternoon is still a quarter of a cup at two in the "
                        + "morning. A phone on the nightstand costs more sleep than most people "
                        + "expect, and the fix is distance, not willpower."),
                new Note("Docker compose notes",
                        "Compose describes several containers in one file: services, the ports they "
                        + "publish, the volumes they keep and the network they share. A service name "
                        + "resolves to its container on that network, which is why an application "
                        + "connects to postgres:5432 and never to localhost. depends_on orders "
                        + "starts, but it does not wait for a service to be ready."),
                new Note("Git rebase workflow",
                        "Interactive rebase rewrites a branch before it is reviewed: reorder, squash "
                        + "or drop commits, and keep the history one clean change per idea. Rebase "
                        + "onto the main branch to pick up its commits, then force push with lease so "
                        + "a teammate's work is never overwritten. Once a branch is shared, prefer a "
                        + "merge over rewriting what others already pulled."),
                new Note("ONNX runtime notes",
                        "An exported model runs through ONNX Runtime on the CPU without a Python "
                        + "process in the loop. Quantizing the weights to eight bits cuts the file "
                        + "and the inference time, and for a sentence encoder the quality loss is "
                        + "small enough that most people cannot see it. The runtime pools threads, so "
                        + "one session shared across requests beats a session per call."),
                new Note("Annual health check",
                        "Booked the yearly physical: blood test, blood pressure, and the usual "
                        + "questions about sleep and exercise. Everything came back normal except "
                        + "vitamin D, so a supplement for the winter. The clinic sends a reminder a "
                        + "month before the next appointment, and the results land in their portal "
                        + "a week after the visit."),
                new Note("Espresso machine",
                        "The machine pulls a double in about twenty five seconds. Grind finer until "
                        + "the shot runs long, coarser if it chokes. Descale every couple of months "
                        + "with citric acid, backflush the group head weekly, and the pressure gauge "
                        + "should sit around nine bar while the pump runs."));
    }

    /**
     * Queries with the notes that answer them. The last five are written the way a person would
     * ask and share no content word with the note that answers them, so a word-overlap ranker
     * cannot find them at all - that gap is what the embeddings are for.
     */
    static List<Query> goldenQueries() {
        return List.of(
                Query.of("how do consumers read events from a topic?", "Kafka notes"),
                Query.of("why is my bread dense and gummy inside?", "Sourdough starter log"),
                Query.of("how do I store and search embeddings in postgres?", "pgvector setup"),
                Query.of("what coffee to water ratio for a pour over?", "Pour-over coffee"),
                Query.of("which endpoint reports that the database is down?", "Spring Boot actuator"),
                Query.of("how should long text be split before embedding?", "Chunking notes"),
                Query.of("how do I combine many commits into one?", "Git rebase workflow"),
                Query.of("how do containers find each other by name?", "Docker compose notes"),
                // No content word in common with the note that answers them:
                Query.of("taking messages at a comfortable rate", "Kafka notes"),
                Query.of("my loaf came out heavy and wet inside", "Sourdough starter log"),
                Query.of("how do I get from the landing strip into town?", "Tokyo, day one"),
                Query.of("a holy place with wood carvings of animals", "Nikko day trip"),
                Query.of("shrinking the download so it answers sooner", "ONNX runtime notes"),
                // Written to be confusable: the medical note is close in meaning to a question
                // about service health, and the espresso note is a second coffee note.
                Query.of("how do I check the health of my services?", "Spring Boot actuator"),
                Query.of("how do I descale the machine?", "Espresso machine"));
    }

    /** Splits every note into the chunks the indexer would store for it. */
    static List<Chunk> chunks(List<Note> notes) {
        TextChunker chunker = new TextChunker();
        List<Chunk> chunks = new ArrayList<>();
        for (Note note : notes) {
            for (TextChunk chunk : chunker.chunk(note.body())) {
                chunks.add(new Chunk(note.title(), chunk.index(), chunk.text()));
            }
        }
        return chunks;
    }

    /**
     * Ranks chunks by a score, highest first, with ties broken by title and then chunk index so
     * the order is reproducible. Titles are de-duplicated: the best chunk of a note stands for
     * the note, the way {@code groupByDocument} collapses a page.
     */
    static List<String> rankByScore(List<Chunk> chunks, java.util.function.ToDoubleFunction<Chunk> score,
            boolean dropZeroScores) {
        List<Chunk> ordered = new ArrayList<>(chunks);
        ordered.sort((a, b) -> {
            int byScore = Double.compare(score.applyAsDouble(b), score.applyAsDouble(a));
            if (byScore != 0) {
                return byScore;
            }
            int byTitle = a.title().compareTo(b.title());
            return byTitle != 0 ? byTitle : Integer.compare(a.index(), b.index());
        });
        Set<String> titles = new LinkedHashSet<>();
        for (Chunk chunk : ordered) {
            if (dropZeroScores && score.applyAsDouble(chunk) <= 0.0) {
                continue;
            }
            titles.add(chunk.title());
        }
        return List.copyOf(titles);
    }

    /**
     * The word-overlap ranker keyword mode uses: chunks are kept when they contain at least one
     * of the query's content words (the SQL side does the same with a text match), then ranked
     * by the share of those words they contain.
     */
    static Ranker lexicalRanker(List<Chunk> chunks) {
        return query -> {
            List<String> terms = LexicalScore.queryTerms(query);
            if (terms.isEmpty()) {
                return List.of();
            }
            return rankByScore(chunks, chunk -> LexicalScore.overlap(terms, chunk.text()), true);
        };
    }

    /**
     * The hybrid ranker: every chunk is scored by {@link HybridScore}, the same blend of cosine
     * and word overlap the service applies to its candidate window, so the evaluation measures
     * the shipped formula rather than a copy of it. No candidate is dropped - the SQL side has
     * already narrowed the window - and ties break like the other rankers.
     */
    static Ranker hybridRanker(List<Chunk> chunks,
            java.util.function.ToDoubleFunction<Chunk> vectorScore) {
        return query -> {
            List<String> terms = LexicalScore.queryTerms(query);
            return rankByScore(chunks, chunk -> HybridScore.blend(vectorScore.applyAsDouble(chunk),
                    LexicalScore.overlap(terms, chunk.text())), false);
        };
    }

    /** Runs every query through one ranker and aggregates the result. */
    static Report evaluate(String label, List<Query> queries, Ranker ranker) {
        List<List<String>> rankings = new ArrayList<>();
        List<Set<String>> relevant = new ArrayList<>();
        for (Query query : queries) {
            rankings.add(ranker.rank(query.text()));
            relevant.add(query.relevantTitles());
        }
        return new Report(label, queries.size(),
                recallAt(rankings, relevant, 1),
                recallAt(rankings, relevant, 3),
                recallAt(rankings, relevant, 5),
                meanReciprocalRank(rankings, relevant));
    }

    /**
     * Share of queries whose relevant note appears in the first {@code k} results. A query with
     * several relevant notes counts once.
     */
    static double recallAt(List<List<String>> rankings, List<Set<String>> relevant, int k) {
        if (rankings.isEmpty()) {
            return 0.0;
        }
        int hits = 0;
        for (int i = 0; i < rankings.size(); i++) {
            List<String> ranked = rankings.get(i);
            if (ranked.subList(0, Math.min(k, ranked.size())).stream()
                    .anyMatch(relevant.get(i)::contains)) {
                hits++;
            }
        }
        return (double) hits / rankings.size();
    }

    /**
     * Mean of 1/rank of the first relevant note per query, 0 when the query found nothing. It
     * rewards putting the right note first, which recall alone does not.
     */
    static double meanReciprocalRank(List<List<String>> rankings, List<Set<String>> relevant) {
        if (rankings.isEmpty()) {
            return 0.0;
        }
        double total = 0.0;
        for (int i = 0; i < rankings.size(); i++) {
            int rank = rankOfFirstRelevant(rankings.get(i), relevant.get(i));
            if (rank > 0) {
                total += 1.0 / rank;
            }
        }
        return total / rankings.size();
    }

    /** 1-based position of the first relevant title, or 0 when none is in the ranking. */
    static int rankOfFirstRelevant(List<String> ranked, Set<String> relevant) {
        for (int i = 0; i < ranked.size(); i++) {
            if (relevant.contains(ranked.get(i))) {
                return i + 1;
            }
        }
        return 0;
    }
}
