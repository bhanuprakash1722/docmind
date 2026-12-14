package com.docmind.api;

import java.util.List;

/**
 * One chunk of a document, as the chunk listing returns it: its position, a short preview
 * of its text, the keyword tags the indexer extracted, and whether its embedding exists
 * yet (a chunk without one cannot be searched or used as the anchor of a related lookup).
 * The preview keeps the listing readable; full text comes from search hits.
 */
public record ChunkSummary(int index, String preview, int length, List<String> keywords,
        boolean indexed) {

    /** Longest preview kept, ellipsis included. */
    public static final int MAX_PREVIEW = 160;

    private static final String ELLIPSIS = "...";

    public ChunkSummary {
        preview = preview == null ? "" : preview;
        keywords = keywords == null ? List.of() : List.copyOf(keywords);
    }

    /** The opening of a chunk, cut at a word boundary and marked with an ellipsis. */
    public static String previewOf(String content) {
        if (content == null) {
            return "";
        }
        String text = content.trim();
        if (text.length() <= MAX_PREVIEW) {
            return text;
        }
        int limit = MAX_PREVIEW - ELLIPSIS.length();
        int cut = text.lastIndexOf(' ', limit);
        if (cut <= 0) {
            cut = limit;
        }
        return text.substring(0, cut).trim() + ELLIPSIS;
    }
}
