package com.docmind.indexer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

class TimedEmbedderTest {

    private final MeterRegistry registry = new SimpleMeterRegistry();

    private static Embedder fake(int dimensions) {
        return new Embedder() {
            @Override
            public int dimensions() {
                return dimensions;
            }

            @Override
            public float[] embed(String text) {
                float[] vector = new float[dimensions];
                vector[0] = text.length();
                return vector;
            }
        };
    }

    private Timer metric() {
        Timer timer = registry.find(TimedEmbedder.METRIC_NAME).timer();
        assertNotNull(timer, "constructing a TimedEmbedder must register the metric");
        return timer;
    }

    @Test
    void delegatesDimensionsAndEmbed() {
        TimedEmbedder timed = new TimedEmbedder(fake(384), registry);

        assertEquals(384, timed.dimensions());
        assertArrayEquals(new float[] {5f}, new float[] {timed.embed("hello")[0]});
    }

    @Test
    void recordsOneTimerSamplePerEmbedCall() {
        TimedEmbedder timed = new TimedEmbedder(fake(384), registry);

        timed.embed("a");
        timed.embed("b");

        assertEquals(2, metric().count());
        assertTrue(metric().totalTime(java.util.concurrent.TimeUnit.NANOSECONDS) > 0);
    }

    @Test
    void recordsOneSamplePerBatchNotPerText() {
        TimedEmbedder timed = new TimedEmbedder(fake(384), registry);

        List<float[]> vectors = timed.embedAll(List.of("a", "b", "c"));

        assertEquals(3, vectors.size());
        assertEquals(1, metric().count(), "a batch is one inference operation, one sample");
    }

    @Test
    void closeReleasesACloseableDelegate() {
        AtomicBoolean closed = new AtomicBoolean();
        TimedEmbedder timed = new TimedEmbedder(new CloseableFake(closed), registry);

        org.junit.jupiter.api.Assertions.assertDoesNotThrow(timed::close);

        assertTrue(closed.get());
    }

    @Test
    void closeIsSafeForANonCloseableDelegate() {
        TimedEmbedder timed = new TimedEmbedder(fake(384), registry);

        org.junit.jupiter.api.Assertions.assertDoesNotThrow(timed::close);
    }

    private static final class CloseableFake implements Embedder, AutoCloseable {
        private final AtomicBoolean closed;

        private CloseableFake(AtomicBoolean closed) {
            this.closed = closed;
        }

        @Override
        public int dimensions() {
            return 1;
        }

        @Override
        public float[] embed(String text) {
            return new float[1];
        }

        @Override
        public void close() {
            closed.set(true);
        }
    }
}
