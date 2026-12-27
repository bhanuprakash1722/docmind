package com.docmind.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Locale;

/**
 * Semantic search request. {@code limit} defaults to 5 and {@code offset} to 0 when
 * omitted; together they page through the ranking. {@code titleContains} restricts hits
 * to documents whose title contains the substring (case-insensitive), {@code tags} to
 * documents carrying at least one of the listed tags, and {@code keywords} to chunks
 * carrying at least one of the listed keyword tags (the extractive keywords the indexer
 * stores per chunk). Tags and keywords are matched case-insensitively.
 *
 * <p>{@code explain} (default false) attaches to each hit the query words its chunk and its
 * keyword tags contain.
 *
 * <p>{@code groupByDocument} (default false) collapses the ranking to the best hit per
 * document before paging, so a page holds distinct documents instead of several chunks of
 * the same one.
 *
 * <p>{@code mode} picks how hits are ranked: {@code semantic} (the default) by embedding
 * similarity, {@code hybrid} by a blend of similarity and word overlap, or {@code keyword}
 * by word overlap alone, which also finds chunks that are not embedded yet. {@code hybrid}
 * stays supported as a shortcut for {@code mode: "hybrid"}; an explicit {@code mode} wins.
 */
public record SearchRequest(
        @NotBlank @Size(max = 1_000) String query,
        @Min(1) @Max(50) Integer limit,
        @Min(0) @Max(100_000) Integer offset,
        @Size(max = 200) String titleContains,
        @Size(max = 20) List<@NotBlank @Size(max = 50) String> tags,
        Boolean hybrid,
        @Size(max = 10) List<@NotBlank @Size(max = 50) String> keywords,
        @Size(max = 20) String mode,
        Boolean groupByDocument,
        Boolean explain,
        Boolean facets) {

    public static final int DEFAULT_LIMIT = 5;

    /** The request without the facets flag, so older call sites keep their arity. */
    public SearchRequest(String query, Integer limit, Integer offset, String titleContains,
            List<String> tags, Boolean hybrid, List<String> keywords, String mode,
            Boolean groupByDocument, Boolean explain) {
        this(query, limit, offset, titleContains, tags, hybrid, keywords, mode, groupByDocument,
                explain, null);
    }

    public SearchRequest(String query, Integer limit) {
        this(query, limit, null, null, null, null, null, null, null, null, null);
    }

    public SearchRequest(String query, Integer limit, Integer offset, String titleContains,
            List<String> tags) {
        this(query, limit, offset, titleContains, tags, null, null, null, null, null, null);
    }

    public SearchRequest(String query, Integer limit, Integer offset, String titleContains,
            List<String> tags, Boolean hybrid) {
        this(query, limit, offset, titleContains, tags, hybrid, null, null, null, null, null);
    }

    public SearchRequest(String query, Integer limit, Integer offset, String titleContains,
            List<String> tags, Boolean hybrid, List<String> keywords) {
        this(query, limit, offset, titleContains, tags, hybrid, keywords, null, null, null, null);
    }

    public SearchRequest(String query, Integer limit, Integer offset, String titleContains,
            List<String> tags, Boolean hybrid, List<String> keywords, String mode) {
        this(query, limit, offset, titleContains, tags, hybrid, keywords, mode, null, null);
    }

    public SearchRequest(String query, Integer limit, Integer offset, String titleContains,
            List<String> tags, Boolean hybrid, List<String> keywords, String mode,
            Boolean groupByDocument) {
        this(query, limit, offset, titleContains, tags, hybrid, keywords, mode, groupByDocument,
                null, null);
    }

    public int limitOrDefault() {
        return limit == null ? DEFAULT_LIMIT : limit;
    }

    public int offsetOrDefault() {
        return offset == null ? 0 : offset;
    }

    public boolean hybridOrDefault() {
        return Boolean.TRUE.equals(hybrid);
    }

    /**
     * The ranking mode: an explicit {@code mode} when given, otherwise hybrid when the
     * {@code hybrid} shortcut is set, otherwise semantic. An unknown mode name is a 400.
     */
    /** Whether each hit carries an explanation of why it matched. */
    public boolean explainOrDefault() {
        return Boolean.TRUE.equals(explain);
    }

    /** Whether the answer carries tag facets counted over the candidate window. */
    public boolean facetsOrDefault() {
        return Boolean.TRUE.equals(facets);
    }

    /** Whether hits are collapsed to one per document (the best one) before paging. */
    public boolean groupByDocumentOrDefault() {
        return Boolean.TRUE.equals(groupByDocument);
    }

    public SearchMode modeOrDefault() {
        SearchMode explicit = SearchMode.parse(mode);
        if (explicit != null) {
            return explicit;
        }
        return hybridOrDefault() ? SearchMode.HYBRID : SearchMode.SEMANTIC;
    }

    /** Lowercased, trimmed title filter, or null when absent or blank. */
    public String titleContainsOrNull() {
        if (titleContains == null || titleContains.isBlank()) {
            return null;
        }
        return titleContains.trim().toLowerCase(Locale.ROOT);
    }

    /** Lowercased, trimmed, de-duplicated tag filters; empty when absent. */
    public List<String> tagsOrEmpty() {
        return normalize(tags);
    }

    /** Lowercased, trimmed, de-duplicated keyword filters; empty when absent. */
    public List<String> keywordsOrEmpty() {
        return normalize(keywords);
    }

    private static List<String> normalize(List<String> values) {
        if (values == null) {
            return List.of();
        }
        return values.stream()
                .map(value -> value.trim().toLowerCase(Locale.ROOT))
                .filter(value -> !value.isEmpty())
                .distinct()
                .toList();
    }
}
