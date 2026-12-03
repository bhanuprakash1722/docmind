package com.docmind.indexer;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.List;

/**
 * Embedder decorator that records inference time: one timer sample per embed call and
 * one per embedAll batch, under {@value #METRIC_NAME}. Exposed at
 * /actuator/metrics/docmind.embedding.latency.
 */
public class TimedEmbedder implements Embedder, AutoCloseable {

    public static final String METRIC_NAME = "docmind.embedding.latency";

    private final Embedder delegate;
    private final Timer timer;

    public TimedEmbedder(Embedder delegate, MeterRegistry registry) {
        this.delegate = delegate;
        this.timer = Timer.builder(METRIC_NAME)
                .description("Time to compute embeddings (one sample per call or batch)")
                .register(registry);
    }

    @Override
    public int dimensions() {
        return delegate.dimensions();
    }

    @Override
    public float[] embed(String text) {
        return timer.record(() -> delegate.embed(text));
    }

    @Override
    public List<float[]> embedAll(List<String> texts) {
        return timer.record(() -> delegate.embedAll(texts));
    }

    /** Releases the delegate when it holds resources (the DJL model does). */
    @Override
    public void close() throws Exception {
        if (delegate instanceof AutoCloseable closeable) {
            closeable.close();
        }
    }
}
