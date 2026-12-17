package com.docmind.api;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class DocumentIndexingTest {

    @Test
    void readyWhenEveryChunkIsEmbedded() {
        assertTrue(new DocumentIndexing(4, 4).ready());
        assertTrue(new DocumentIndexing(4, 4, true).ready());
    }

    @Test
    void notReadyWhileChunksAreMissingTheirEmbedding() {
        assertFalse(new DocumentIndexing(4, 3).ready());
    }

    @Test
    void aDocumentWithoutChunksIsNotReady() {
        assertFalse(new DocumentIndexing(0, 0).ready(), "not indexed at all is not ready");
    }
}
