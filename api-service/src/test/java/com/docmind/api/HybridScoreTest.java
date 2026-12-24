package com.docmind.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The hybrid blend on its own: the arithmetic, and the property that justifies it - a chunk
 * holding the query's exact words can outrank a chunk that is only closer in embedding space.
 */
class HybridScoreTest {

    @Test
    void weighsTheVectorAndTheWordsEqually() {
        assertEquals(0.5, HybridScore.VECTOR_WEIGHT);
        assertEquals(0.5, HybridScore.blend(1.0, 0.0), 1e-12, "cosine alone is worth half");
        assertEquals(0.5, HybridScore.blend(0.0, 1.0), 1e-12, "so is a perfect word match");
        assertEquals(1.0, HybridScore.blend(1.0, 1.0), 1e-12);
        assertEquals(0.0, HybridScore.blend(0.0, 0.0), 1e-12);
        assertEquals(0.75, HybridScore.blend(0.8, 0.7), 1e-12);
    }

    @Test
    void exactWordsLiftAChunkPastACloserVector() {
        double closerVector = HybridScore.blend(0.60, 0.0);
        double exactWords = HybridScore.blend(0.50, 1.0);

        assertTrue(exactWords > closerVector,
                "a chunk holding every query word at 0.50 cosine beats one holding none at 0.60");
    }

    @Test
    void theBlendStaysWithinTheRangeOfACosineScore() {
        for (double vector = 0.0; vector <= 1.0; vector += 0.25) {
            for (double lexical = 0.0; lexical <= 1.0; lexical += 0.25) {
                double blended = HybridScore.blend(vector, lexical);
                assertTrue(blended >= 0.0 && blended <= 1.0, "out of range: " + blended);
            }
        }
    }
}
