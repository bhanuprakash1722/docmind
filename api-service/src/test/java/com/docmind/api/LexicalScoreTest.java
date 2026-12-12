package com.docmind.api;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class LexicalScoreTest {

    @Test
    void queryTermsDropStopwordsShortWordsAndPunctuation() {
        assertEquals(List.of("consumers", "read", "events"),
                LexicalScore.queryTerms("How do consumers read events?"));
    }

    @Test
    void queryTermsAreLowercasedDeduplicatedAndKeepFirstOccurrenceOrder() {
        assertEquals(List.of("kafka", "offsets"),
                LexicalScore.queryTerms("Kafka OFFSETS, kafka offsets"));
    }

    @Test
    void queryTermsOfNullOrBlankQueryAreEmpty() {
        assertEquals(List.of(), LexicalScore.queryTerms(null));
        assertEquals(List.of(), LexicalScore.queryTerms("  "));
        assertEquals(List.of(), LexicalScore.queryTerms("how do i do it"));
    }

    @Test
    void overlapCountsWholeWordsPresentInTheChunk() {
        List<String> terms = List.of("consumers", "read", "events");

        assertEquals(1.0, LexicalScore.overlap(terms, "Consumers read events at their own pace."),
                1e-9);
        assertEquals(2.0 / 3.0,
                LexicalScore.overlap(terms, "Kafka consumers read from a topic"), 1e-9);
        assertEquals(0.0, LexicalScore.overlap(terms, "bread goes dense when the starter is weak"),
                1e-9);
    }

    @Test
    void overlapDoesNotMatchInsideLongerWords() {
        assertEquals(0.0, LexicalScore.overlap(List.of("read"), "already readjusted"), 1e-9);
        assertEquals(1.0, LexicalScore.overlap(List.of("read"), "already read, then readjusted"),
                1e-9);
    }

    @Test
    void presentTermsKeepsTheWordsFoundInTheTextInTermOrder() {
        assertEquals(List.of("consumers", "events"),
                LexicalScore.presentTerms(List.of("consumers", "read", "events"),
                        "Consumers of the log see events pile up"));
        assertEquals(List.of(), LexicalScore.presentTerms(List.of("kafka"), "no match here"));
        assertEquals(List.of(), LexicalScore.presentTerms(List.of(), "any text"));
    }

    @Test
    void overlapIsZeroWhenThereIsNothingToMatchOn() {
        assertEquals(0.0, LexicalScore.overlap(List.of(), "any text"), 1e-9);
        assertEquals(0.0, LexicalScore.overlap(null, "any text"), 1e-9);
        assertEquals(0.0, LexicalScore.overlap(List.of("kafka"), null), 1e-9);
        assertEquals(0.0, LexicalScore.overlap(List.of("kafka"), ""), 1e-9);
    }
}
