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
 * to documents whose title contains the substring (case-insensitive), and {@code tags}
 * to documents carrying at least one of the listed tags (matched case-insensitively).
 *
 * <p>{@code hybrid} (default false) switches from pure vector ranking to a blend of
 * vector similarity and lexical overlap with the query.
 */
public record SearchRequest(
        @NotBlank @Size(max = 1_000) String query,
        @Min(1) @Max(50) Integer limit,
        @Min(0) @Max(100_000) Integer offset,
        @Size(max = 200) String titleContains,
        @Size(max = 20) List<@NotBlank @Size(max = 50) String> tags,
        Boolean hybrid) {

    public static final int DEFAULT_LIMIT = 5;

    public SearchRequest(String query, Integer limit) {
        this(query, limit, null, null, null, null);
    }

    public SearchRequest(String query, Integer limit, Integer offset, String titleContains,
            List<String> tags) {
        this(query, limit, offset, titleContains, tags, null);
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

    /** Lowercased, trimmed title filter, or null when absent or blank. */
    public String titleContainsOrNull() {
        if (titleContains == null || titleContains.isBlank()) {
            return null;
        }
        return titleContains.trim().toLowerCase(Locale.ROOT);
    }

    /** Lowercased, trimmed, de-duplicated tag filters; empty when absent. */
    public List<String> tagsOrEmpty() {
        if (tags == null) {
            return List.of();
        }
        return tags.stream()
                .map(tag -> tag.trim().toLowerCase(Locale.ROOT))
                .filter(tag -> !tag.isEmpty())
                .distinct()
                .toList();
    }
}
