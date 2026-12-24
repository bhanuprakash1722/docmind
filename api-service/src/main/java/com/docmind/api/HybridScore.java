package com.docmind.api;

/**
 * The hybrid blend: one number that combines how close a chunk sits in embedding space with how
 * much of the query it contains word for word. The vector half carries the meaning; the lexical
 * half recovers chunks that hold the query's exact words but sit further away, which is the case
 * cosine similarity alone loses. The two weigh the same, so a perfect word match lifts a chunk
 * from mid-window towards the top, while a chunk that is close in meaning but shares no word
 * with the query still ranks.
 *
 * <p>It lives here rather than inside {@link SearchService} because the retrieval evaluation
 * measures the formula the service ships - a second copy of the arithmetic would let the two
 * drift apart, and the measured numbers would stop describing the running code.
 */
final class HybridScore {

    /** Weight of the vector score; the lexical overlap takes the rest. */
    static final double VECTOR_WEIGHT = 0.5;

    private HybridScore() {
    }

    /**
     * Blended score for a vector score and a lexical overlap, both in [0, 1]. The result stays
     * in [0, 1], so it is comparable with a plain cosine score.
     */
    static double blend(double vectorScore, double lexicalOverlap) {
        return VECTOR_WEIGHT * vectorScore + (1 - VECTOR_WEIGHT) * lexicalOverlap;
    }
}
