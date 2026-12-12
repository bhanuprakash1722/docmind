package com.docmind.api;

import java.util.List;

/**
 * The best-matching sentence of a hit's chunk, plus the query words it contains. It lets
 * a caller show why a hit matched without reading the whole chunk; the words are returned
 * as plain text so the caller decides how to mark them.
 */
public record Snippet(String text, List<String> terms) {

    public Snippet {
        text = text == null ? "" : text;
        terms = terms == null ? List.of() : List.copyOf(terms);
    }
}
