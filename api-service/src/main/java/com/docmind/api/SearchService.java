package com.docmind.api;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Semantic search: embeds the query with the same model the indexer used for the
 * chunks, then asks pgvector for the nearest chunk embeddings by cosine distance,
 * optionally narrowed by title/tag filters and paged with limit/offset.
 *
 * <p>{@code keywords} narrows the chunks themselves: a chunk qualifies when it carries at
 * least one of the listed extractive keyword tags, which is finer than the document-level
 * tag filter.
 *
 * <p>With {@code hybrid: true} the vector ranking only picks a candidate window; the
 * window is then reranked by a blend of cosine similarity and lexical overlap with the
 * query, and the page is taken from that reranked order. Cosine similarity alone misses
 * chunks that use the query's exact words but sit a little further away in embedding
 * space, which is the case lexical scoring recovers.
 *
 * <p>{@code mode: "keyword"} skips the embedding and ranks by word overlap alone, which also
 * reaches chunks that have not been indexed yet.
 *
 * <p>{@code facets: true} adds tag counts to the answer: for every document tag in the
 * candidate window, how many distinct documents carry it. They are counted from the rows the
 * search already fetched, so a facet cannot disagree with the hits it came with, and no
 * second query is spent on them.
 *
 * <p>Every hit comes back with a snippet: the chunk sentence that best covers the query's
 * content words, so a caller can show why the hit matched.
 *
 * <p>The answer also reports what the search cost: the total, the time spent embedding the
 * query and the time spent in the database query, each of which is also recorded as a timer
 * ({@value #LATENCY_METRIC}, {@value #EMBEDDING_METRIC}, {@value #QUERY_METRIC}).
 */
@Service
public class SearchService {

    /** Vector candidates pulled per requested hit before hybrid reranking. */
    static final int CANDIDATE_OVERSAMPLE = 4;

    /** Ceiling on the hybrid candidate window, so a deep offset cannot pull everything. */
    static final int MAX_CANDIDATES = 500;

    /** Ceiling on the number of facets in one answer. */
    static final int MAX_FACETS = 10;

    /** Total time to answer one search, from the request arriving to the hits going out. */
    static final String LATENCY_METRIC = "docmind.search.latency";

    /** Time spent embedding the query, a subset of {@link #LATENCY_METRIC}. */
    static final String EMBEDDING_METRIC = "docmind.search.embedding.latency";

    /** Time spent in the database query, a subset of {@link #LATENCY_METRIC}. */
    static final String QUERY_METRIC = "docmind.search.query.latency";

    /** Blended score first, then the vector score, then chunk identity so ties are stable. */
    private static final Comparator<SearchHit> HYBRID_ORDER = Comparator
            .comparingDouble(SearchHit::score).reversed()
            .thenComparing(Comparator.comparingDouble(SearchHit::vectorScore).reversed())
            .thenComparing(SearchHit::documentId)
            .thenComparingInt(SearchHit::chunkIndex);

    private final Embedder embedder;
    private final SearchStore store;
    private final Timer totalTimer;
    private final Timer embeddingTimer;
    private final Timer queryTimer;

    /** A service without metrics, for tests and for callers that do not register any. */
    public SearchService(Embedder embedder, SearchStore store) {
        this(embedder, store, new SimpleMeterRegistry());
    }

    public SearchService(Embedder embedder, SearchStore store, MeterRegistry registry) {
        this.embedder = embedder;
        this.store = store;
        this.totalTimer = Timer.builder(LATENCY_METRIC)
                .description("Time to answer one search request")
                .register(registry);
        this.embeddingTimer = Timer.builder(EMBEDDING_METRIC)
                .description("Time spent embedding the search query")
                .register(registry);
        this.queryTimer = Timer.builder(QUERY_METRIC)
                .description("Time spent in the search database query")
                .register(registry);
    }

    /**
     * Answers a search and reports what it cost: the hits, the total time inside the service,
     * the two halves worth knowing separately - embedding the query and the database query -
     * and, when asked for, the tag facets of the candidate window. Explanations are attached
     * inside the measured span, so the total covers them.
     */
    public SearchResponse search(SearchRequest request) {
        long startNanos = System.nanoTime();
        Ranking ranking = new Ranking();
        List<SearchHit> hits = ranked(request, ranking);
        if (request.explainOrDefault()) {
            List<String> terms = LexicalScore.queryTerms(request.query());
            hits = hits.stream().map(hit -> explain(hit, terms)).toList();
        }
        long totalNanos = System.nanoTime() - startNanos;
        totalTimer.record(Duration.ofNanos(totalNanos));
        embeddingTimer.record(Duration.ofNanos(ranking.embeddingNanos));
        queryTimer.record(Duration.ofNanos(ranking.queryNanos));
        return new SearchResponse(millis(totalNanos), millis(ranking.embeddingNanos),
                millis(ranking.queryNanos), ranking.facets, hits);
    }

    /** Why a hit matched: the query words in its chunk text and in its keyword tags. */
    private static SearchHit explain(SearchHit hit, List<String> terms) {
        return hit.withExplanation(new Explanation(
                LexicalScore.presentTerms(terms, hit.content()),
                LexicalScore.presentTerms(terms, String.join(" ", hit.keywords()))));
    }

    /**
     * Nanoseconds as milliseconds with three decimals, so the payload stays readable. Rounding
     * happens at the microsecond, which is finer than any timer here can resolve.
     */
    private static double millis(long nanos) {
        return Math.round(nanos / 1_000.0) / 1_000.0;
    }

    /** What one ranking produced besides the hits, filled in as the work happens. */
    private static final class Ranking {

        private long embeddingNanos;
        private long queryNanos;
        private List<SearchFacet> facets = List.of();
    }

    /** The ranked page for a request, before any explanation is attached. */
    private List<SearchHit> ranked(SearchRequest request, Ranking ranking) {
        SearchMode mode = request.modeOrDefault();
        String titleContains = request.titleContainsOrNull();
        List<String> tags = request.tagsOrEmpty();
        List<String> keywords = request.keywordsOrEmpty();
        List<String> terms = LexicalScore.queryTerms(request.query());
        if (mode == SearchMode.KEYWORD) {
            return keywordSearch(request, terms, titleContains, tags, keywords, ranking);
        }
        long embeddingStart = System.nanoTime();
        float[] queryVector = embedder.embed(request.query());
        ranking.embeddingNanos = System.nanoTime() - embeddingStart;
        if (mode == SearchMode.HYBRID) {
            return hybridSearch(request, queryVector, titleContains, tags, keywords, terms, ranking);
        }
        boolean inMemory = request.groupByDocumentOrDefault() || request.facetsOrDefault();
        if (!inMemory) {
            // Nothing to collapse or count: let the database page the vector ranking directly.
            List<SearchHit> rows = findNearest(queryVector, request.limitOrDefault(),
                    request.offsetOrDefault(), titleContains, tags, keywords, ranking);
            return rows.stream().map(hit -> withSnippet(hit, terms)).toList();
        }
        int window = window(request.offsetOrDefault(), request.limitOrDefault());
        List<SearchHit> rows = findNearest(queryVector, window, 0, titleContains, tags, keywords,
                ranking);
        ranking.facets = facetsOf(rows);
        return page(rows.stream()
                .map(hit -> withSnippet(hit, terms))
                .sorted(HYBRID_ORDER)
                .toList(), request);
    }

    /** The database query, timed on its own so the payload can separate it from the model. */
    private List<SearchHit> findNearest(float[] queryVector, int limit, int offset,
            String titleContains, List<String> tags, List<String> keywords, Ranking ranking) {
        long start = System.nanoTime();
        List<SearchHit> rows = store.findNearest(queryVector, limit, offset, titleContains, tags,
                keywords);
        ranking.queryNanos += System.nanoTime() - start;
        return rows;
    }

    /** Candidate window for in-memory ranking: oversampled, capped, and bounded. */
    private static int window(int offset, int limit) {
        return Math.min(MAX_CANDIDATES, (offset + limit) * CANDIDATE_OVERSAMPLE);
    }

    /**
     * One page of an already ranked list. With {@code groupByDocument} only the best hit per
     * document survives, so a page holds distinct documents instead of several chunks of the
     * same one; the offset is applied after that collapse.
     */
    private static List<SearchHit> page(List<SearchHit> ranked, SearchRequest request) {
        List<SearchHit> rows = request.groupByDocumentOrDefault()
                ? firstHitPerDocument(ranked)
                : ranked;
        return rows.stream()
                .skip(request.offsetOrDefault())
                .limit(request.limitOrDefault())
                .toList();
    }

    /** The first (best) hit of each document, in ranking order. */
    private static List<SearchHit> firstHitPerDocument(List<SearchHit> ranked) {
        Map<UUID, SearchHit> best = new LinkedHashMap<>();
        for (SearchHit hit : ranked) {
            best.putIfAbsent(hit.documentId(), hit);
        }
        return List.copyOf(best.values());
    }

    /**
     * Word-overlap search: no embedding is computed, so chunks that are not indexed yet are
     * searchable too. A query with no content words left after stopword removal matches
     * nothing rather than everything.
     */
    private List<SearchHit> keywordSearch(SearchRequest request, List<String> terms,
            String titleContains, List<String> tags, List<String> keywords, Ranking ranking) {
        if (terms.isEmpty()) {
            return List.of();
        }
        int window = window(request.offsetOrDefault(), request.limitOrDefault());
        long start = System.nanoTime();
        List<SearchHit> rows = store.findByKeywords(terms, window, titleContains, tags, keywords);
        ranking.queryNanos += System.nanoTime() - start;
        ranking.facets = facetsOf(rows);
        return page(rows.stream()
                .map(hit -> withKeywordScore(hit, terms))
                .sorted(HYBRID_ORDER)
                .toList(), request);
    }

    /**
     * "More like this": the chunks closest to one stored chunk by its own embedding, with
     * the anchor chunk left out. Related hits carry no snippet, because there is no query
     * text for a snippet to match.
     */
    public List<SearchHit> related(UUID documentId, int chunkIndex, int limit) {
        float[] vector = store.findEmbedding(documentId, chunkIndex)
                .orElseThrow(() -> new ChunkNotIndexedException(documentId, chunkIndex));
        return store.findNearestExcluding(vector, documentId, chunkIndex, limit);
    }

    /**
     * Reranks a vector candidate window by the blended score and pages the result. The
     * offset is applied after reranking, so every page is a page of the hybrid ranking
     * rather than of the vector ranking.
     */
    private List<SearchHit> hybridSearch(SearchRequest request, float[] queryVector,
            String titleContains, List<String> tags, List<String> keywords, List<String> terms,
            Ranking ranking) {
        int window = window(request.offsetOrDefault(), request.limitOrDefault());
        List<SearchHit> rows = findNearest(queryVector, window, 0, titleContains, tags, keywords,
                ranking);
        ranking.facets = facetsOf(rows);
        return page(rows.stream()
                .map(hit -> withSnippet(blend(hit, terms), terms))
                .sorted(HYBRID_ORDER)
                .toList(), request);
    }

    private static SearchHit blend(SearchHit hit, List<String> terms) {
        double lexical = LexicalScore.overlap(terms, hit.content());
        return hit.withScores(HybridScore.blend(hit.vectorScore(), lexical), hit.vectorScore(),
                lexical);
    }

    /** Keyword mode: the score is the word-overlap share, and no vector is involved. */
    private static SearchHit withKeywordScore(SearchHit hit, List<String> terms) {
        double overlap = LexicalScore.overlap(terms, hit.content());
        return hit.withScores(overlap, 0.0, overlap)
                .withSnippet(SnippetExtractor.of(hit.content(), terms));
    }

    private static SearchHit withSnippet(SearchHit hit, List<String> terms) {
        return hit.withSnippet(SnippetExtractor.of(hit.content(), terms));
    }

    /**
     * Tag facets over the rows a search already fetched: for each document tag, how many
     * distinct documents carry it. Counting from these rows is what keeps a facet in step with
     * the hits - the same filter produced both - instead of asking the database a second
     * question that could answer differently.
     */
    static List<SearchFacet> facetsOf(List<SearchHit> rows) {
        Map<String, Set<UUID>> documentsByTag = new HashMap<>();
        for (SearchHit hit : rows) {
            for (String tag : hit.tags()) {
                documentsByTag.computeIfAbsent(tag, key -> new HashSet<>()).add(hit.documentId());
            }
        }
        return documentsByTag.entrySet().stream()
                .map(entry -> new SearchFacet(entry.getKey(), entry.getValue().size()))
                .sorted(Comparator.comparingInt(SearchFacet::count).reversed()
                        .thenComparing(SearchFacet::tag))
                .limit(MAX_FACETS)
                .toList();
    }
}
