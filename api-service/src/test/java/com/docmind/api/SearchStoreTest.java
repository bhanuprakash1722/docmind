package com.docmind.api;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class SearchStoreTest {

    @Test
    void vectorLiteralUsesPgvectorTextFormat() {
        assertEquals("[1.0,-2.5,0.0]", SearchStore.toVectorLiteral(new float[] {1f, -2.5f, 0f}));
        assertEquals("[]", SearchStore.toVectorLiteral(new float[0]));
    }

    @Test
    void likeEscapingQuotesWildcardsAndTheEscapeChar() {
        assertEquals("plain", SearchStore.escapeLike("plain"));
        assertEquals("50\\% off", SearchStore.escapeLike("50% off"));
        assertEquals("a\\_b", SearchStore.escapeLike("a_b"));
        assertEquals("back\\\\slash", SearchStore.escapeLike("back\\slash"));
    }
}
