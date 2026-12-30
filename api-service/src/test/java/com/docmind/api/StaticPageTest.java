package com.docmind.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/**
 * The demo page is a static resource: Spring Boot serves anything under
 * {@code src/main/resources/static} at the root path, so the only thing a unit test can
 * check here is that the file is on the classpath where that handler looks, and that what
 * it contains matches the API it claims to call. The page itself is exercised in a browser
 * (see README), not by these tests.
 */
class StaticPageTest {

    private static final String PAGE = "/static/index.html";

    private String page() throws IOException {
        try (InputStream stream = getClass().getResourceAsStream(PAGE)) {
            assertNotNull(stream, PAGE + " must be on the classpath for Spring Boot to serve it");
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static int count(String text, String needle) {
        int found = 0;
        int index = text.indexOf(needle);
        while (index >= 0) {
            found++;
            index = text.indexOf(needle, index + needle.length());
        }
        return found;
    }

    @Test
    void theDemoPageIsWhereSpringBootServesStaticResources() throws IOException {
        String html = page();

        assertTrue(html.startsWith("<!doctype html>"), "a complete HTML document");
        assertTrue(html.stripTrailing().endsWith("</html>"), "the document is closed");
        assertTrue(html.contains("<title>DocMind"), "it is the DocMind page");
        assertTrue(html.length() > 2_000, "it is the real page, not a placeholder");
    }

    @Test
    void thePageCallsTheEndpointsItShows() throws IOException {
        String html = page();

        assertTrue(html.contains("\"/api/search\""), "search goes to POST /api/search");
        assertTrue(html.contains("\"/api/stats\""), "the counts come from GET /api/stats");
        assertTrue(html.contains("\"/api/documents\""), "adding a document goes to POST /api/documents");
    }

    @Test
    void everySearchModeAndFlagIsReachableFromThePage() throws IOException {
        String html = page();

        assertTrue(html.contains("value=\"semantic\""));
        assertTrue(html.contains("value=\"hybrid\""));
        assertTrue(html.contains("value=\"keyword\""));
        assertTrue(html.contains("groupByDocument"), "the one-hit-per-document flag");
        assertTrue(html.contains("explain"), "the explanation flag");
        assertTrue(html.contains("titleContains"), "the title filter");
    }

    @Test
    void thePageLoadsNothingFromOutsideTheService() throws IOException {
        String html = page();

        assertFalse(html.contains("http://"), "no absolute URLs, so it works offline");
        assertFalse(html.contains("https://"), "no CDN, font or asset host");
        assertFalse(html.matches("(?is).*<script[^>]+src=.*"), "all script is inline");
        assertFalse(html.matches("(?is).*<link[^>]+href=.*"), "no external stylesheet");
        assertFalse(html.matches("(?is).*<img.*"), "no image assets to fetch");
    }

    @Test
    void thePageReadsTheSearchResponseShape() throws IOException {
        String html = page();

        assertTrue(html.contains("data.hits"), "hits come from the response object, not a bare array");
        assertTrue(html.contains("data.tookMs"), "the page shows what the search cost");
        assertTrue(html.contains("data.embeddingMs"), "and the embedding half of it");
        assertTrue(html.contains("data.queryMs"), "and the query half");
    }

    @Test
    void thePageAsksForFacetsAndCanNarrowByOne() throws IOException {
        String html = page();

        assertTrue(html.contains("facets: true"), "the page asks for tag facets");
        assertTrue(html.contains("data.facets"), "and renders them");
        assertTrue(html.contains("data-tag"), "a facet chip carries the tag it narrows by");
        assertTrue(html.contains("hit.tags"), "hits show the document's own tags");
    }

    @Test
    void thePageShowsDocumentsWithTheirIndexingProgress() throws IOException {
        String html = page();

        assertTrue(html.contains("loadDocuments"), "the page lists the documents");
        assertTrue(html.contains("\"/api/documents\""), "from the documents endpoint");
        assertTrue(html.contains("\"/chunks\""), "and asks for a document's chunks");
        assertTrue(html.contains("indexing.embeddedChunks") && html.contains("indexing.ready"),
                "the detail shows indexing progress, not just the text");
        assertTrue(html.contains("/reindex"), "and offers a reindex for a document that failed");
        assertTrue(html.contains("escapeHtml(chunk.preview)"), "chunk previews are escaped");
        assertTrue(html.contains("escapeHtml(doc.title)"), "document titles are escaped");
    }

    @Test
    void everyHitCanAskForWhatIsNearIt() throws IOException {
        String html = page();

        assertTrue(html.contains("\"/api/documents/\""), "the related call starts at the documents path");
        assertTrue(html.contains("\"/chunks/\"") && html.contains("\"/related?limit=5\""),
                "it asks the related-chunks endpoint for the hit's own chunk");
        assertTrue(html.contains("encodeURIComponent(button.getAttribute(\"data-chunk\"))"),
                "the chunk index comes from the hit, encoded rather than pasted in");
        assertTrue(html.contains("data-doc=\""), "each hit carries the document id to ask about");
        assertTrue(html.contains("function renderRelated"), "related chunks are rendered");
        assertTrue(html.contains("escapeHtml(hit.content)"), "and their text is escaped like the rest");
        assertTrue(html.contains("function wireRelated"), "the buttons are wired after a search");
    }

    @Test
    void aNewSearchAlwaysStartsAtPageOne() throws IOException {
        String html = page();

        assertTrue(html.contains("id=\"prev-page\"") && html.contains("id=\"next-page\""),
                "the page can move between pages");
        assertTrue(html.contains("if (!keepPage) { pageOffset = 0; }"),
                "a search that is not a page step resets the offset");
        assertEquals(1, count(html, "keepPage: true"),
                "only the page stepper keeps the offset; everything else starts at page one");
        assertTrue(html.contains("pageOffset = 0; });"),
                "changing the page size or the mode also drops back to page one");
        assertTrue(html.contains("dispatchEvent(new Event(\"submit\""),
                "a facet click runs a normal search, so it resets the page too");
    }

    @Test
    void documentTextIsEscapedBeforeItIsRendered() throws IOException {
        String html = page();

        assertTrue(html.contains("function escapeHtml"), "an escaper exists");
        assertTrue(html.contains("escapeHtml(hit.title)"), "titles are escaped");
        assertTrue(html.contains("highlight(snippet, terms)"), "snippets are escaped inside the highlighter");
        assertTrue(html.contains("escapeHtml(word)"), "keywords are escaped");
        assertEquals(html.indexOf("function highlight"), html.lastIndexOf("function highlight"),
                "one highlighter, so there is no unescaped render path next to it");
    }
}
