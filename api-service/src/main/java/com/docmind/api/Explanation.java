package com.docmind.api;

import java.util.List;

/**
 * Why a hit matched: the query's content words that appear in the chunk text, and the ones
 * that appear among the chunk's stored keyword tags. Both are computed from data the hit
 * already carries, so an explanation costs no extra query.
 */
public record Explanation(List<String> matchedTerms, List<String> keywordsMatched) {

    public Explanation {
        matchedTerms = matchedTerms == null ? List.of() : List.copyOf(matchedTerms);
        keywordsMatched = keywordsMatched == null ? List.of() : List.copyOf(keywordsMatched);
    }
}
