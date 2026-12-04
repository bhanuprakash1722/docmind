package com.docmind.indexer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class KeywordExtractorTest {

    private final KeywordExtractor extractor = new KeywordExtractor();

    @Test
    void ranksByFrequency() {
        List<String> keywords = extractor.extract(
                "Kafka stores records. Consumers read records, and consumers track offsets. Records persist.");

        assertEquals("records", keywords.get(0));
        assertEquals("consumers", keywords.get(1));
    }

    @Test
    void dropsStopwordsAndShortWords() {
        List<String> keywords = extractor.extract("The cat and the dog are in it, so we go to a zoo");

        assertTrue(keywords.containsAll(List.of("cat", "dog", "zoo")));
        assertTrue(keywords.stream().noneMatch(w -> w.equals("the") || w.equals("and") || w.length() < 3));
    }

    @Test
    void tiesKeepFirstOccurrenceOrder() {
        assertEquals(List.of("zebra", "apple", "mango"), extractor.extract("zebra apple mango"));
    }

    @Test
    void isCaseInsensitiveAndSplitsOnPunctuation() {
        assertEquals(List.of("kafka"), extractor.extract("Kafka, KAFKA; kafka!"));
    }

    @Test
    void honorsTheKeywordLimit() {
        assertEquals(2, new KeywordExtractor(2).extract("alpha beta gamma delta").size());
        assertEquals(KeywordExtractor.DEFAULT_MAX_KEYWORDS,
                extractor.extract("alpha beta gamma delta epsilon zeta eta").size());
    }

    @Test
    void skipsNonAsciiWordsSoLiteralsStayQuotingFree() {
        assertEquals(List.of("plain"), extractor.extract("plain caf\u00e9 na\u00efve"));
    }

    @Test
    void blankOrNullGivesNoKeywords() {
        assertEquals(List.of(), extractor.extract("   "));
        assertEquals(List.of(), extractor.extract(null));
        assertEquals(List.of(), extractor.extract("the and of"));
    }

    @Test
    void rejectsNonPositiveLimit() {
        assertThrows(IllegalArgumentException.class, () -> new KeywordExtractor(0));
    }
}
