package com.docmind.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class ChunkSummaryTest {

    @Test
    void shortContentIsPreviewedUnchanged() {
        assertEquals("Kafka consumers read events.", ChunkSummary.previewOf("  Kafka consumers read events.  "));
    }

    @Test
    void longContentIsCutAtAWordBoundaryWithAnEllipsis() {
        String content = "word ".repeat(60).trim();

        String preview = ChunkSummary.previewOf(content);

        assertTrue(preview.length() <= ChunkSummary.MAX_PREVIEW, "preview stays within the limit");
        assertTrue(preview.endsWith("..."), "a cut is marked");
        assertFalse(preview.contains("  "), "no double space from a mid-word cut");
        assertTrue(preview.startsWith("word word"), "the opening is kept");
    }

    @Test
    void contentWithoutSpacesIsCutAtTheLimit() {
        String preview = ChunkSummary.previewOf("x".repeat(400));

        assertEquals(ChunkSummary.MAX_PREVIEW, preview.length());
        assertTrue(preview.endsWith("..."));
    }

    @Test
    void contentShorterThanTheLimitKeepsEverything() {
        String content = "x".repeat(ChunkSummary.MAX_PREVIEW);

        assertEquals(content, ChunkSummary.previewOf(content));
    }

    @Test
    void missingContentGivesAnEmptyPreview() {
        assertEquals("", ChunkSummary.previewOf(null));
        assertEquals("", ChunkSummary.previewOf("   "));
    }

    @Test
    void keywordsDefaultToEmpty() {
        assertEquals(List.of(), new ChunkSummary(0, "text", 4, null, false).keywords());
    }
}
