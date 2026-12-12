package com.docmind.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class SnippetExtractorTest {

    @Test
    void picksTheSentenceCoveringMostQueryWords() {
        String content = "Bread goes dense when the starter is weak. "
                + "Consumers read events at their own pace. Kafka stores the log.";

        Snippet snippet = SnippetExtractor.of(content, List.of("consumers", "read", "events"));

        assertEquals("Consumers read events at their own pace.", snippet.text());
        assertEquals(List.of("consumers", "read", "events"), snippet.terms());
    }

    @Test
    void earliestSentenceWinsATie() {
        String content = "Kafka notes here. Offsets are tracked. Kafka again.";

        assertEquals("Kafka notes here.", SnippetExtractor.of(content, List.of("kafka")).text());
    }

    @Test
    void fallsBackToTheFirstSentenceWhenNothingMatches() {
        Snippet snippet = SnippetExtractor.of("The first sentence. The second one.",
                List.of("orthogonal"));

        assertEquals("The first sentence.", snippet.text());
        assertEquals(List.of(), snippet.terms());
    }

    @Test
    void contentWithoutSentenceBreaksIsOneSnippet() {
        Snippet snippet = SnippetExtractor.of("  kafka consumers read  ", List.of("kafka"));

        assertEquals("kafka consumers read", snippet.text());
        assertEquals(List.of("kafka"), snippet.terms());
    }

    @Test
    void lineBreaksSeparateSentences() {
        assertEquals(List.of("first line", "second line.", "third"),
                SnippetExtractor.sentences("first line\nsecond line.\n\nthird"));
    }

    @Test
    void longSentencesAreCutAtAWordBoundary() {
        String sentence = "word ".repeat(80).trim();

        String cut = SnippetExtractor.truncate(sentence);

        assertTrue(cut.length() <= SnippetExtractor.MAX_LENGTH, "the snippet stays within the limit");
        assertTrue(cut.endsWith("..."), "a cut is marked");
        assertFalse(cut.contains("  "), "no double space from a mid-word cut");
        assertEquals("short one", SnippetExtractor.truncate("short one"));
    }

    @Test
    void blankContentGivesAnEmptySnippet() {
        assertEquals(new Snippet("", List.of()), SnippetExtractor.of("   ", List.of("kafka")));
        assertEquals(new Snippet("", List.of()), SnippetExtractor.of(null, List.of("kafka")));
    }
}
