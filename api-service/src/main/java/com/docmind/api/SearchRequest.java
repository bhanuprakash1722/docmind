package com.docmind.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Semantic search request. {@code limit} defaults to 5 when omitted. */
public record SearchRequest(
        @NotBlank @Size(max = 1_000) String query,
        @Min(1) @Max(50) Integer limit) {

    public static final int DEFAULT_LIMIT = 5;

    public int limitOrDefault() {
        return limit == null ? DEFAULT_LIMIT : limit;
    }
}
