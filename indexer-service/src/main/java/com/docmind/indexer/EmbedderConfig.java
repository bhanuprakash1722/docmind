package com.docmind.indexer;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Chooses the embedder: the real local model by default, the deterministic one on
 * request. Either way it is wrapped in a TimedEmbedder so inference latency lands on
 * the docmind.embedding.latency metric.
 */
@Configuration
public class EmbedderConfig {

    @Bean(destroyMethod = "close")
    public Embedder embedder(@Value("${docmind.embedder:djl}") String kind, MeterRegistry registry) {
        Embedder delegate = "deterministic".equalsIgnoreCase(kind)
                ? new DeterministicEmbedder()
                : new DjlEmbedder();
        return new TimedEmbedder(delegate, registry);
    }
}
