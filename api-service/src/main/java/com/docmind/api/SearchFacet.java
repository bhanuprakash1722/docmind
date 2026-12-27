package com.docmind.api;

/**
 * One facet of a search: a document tag and how many documents in the candidate window carry
 * it. The count is the number of distinct documents, not chunks, so it answers the question a
 * facet chip asks - how much would narrowing by this tag leave.
 *
 * <p>Counts are taken from the rows the search already fetched, which is what keeps them in
 * step with the hits: a tag's count is exactly the number of results the same query with that
 * tag filter would return inside the same window, because it is counted from the same rows
 * rather than from a second query over the index.
 */
public record SearchFacet(String tag, int count) {
}
