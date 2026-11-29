package com.docmind.indexer;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/**
 * Declares the document-created topic, mirroring the api-service config. Both services
 * declare it because either can boot first: if the consumer starts against a fresh
 * broker, its metadata fetch would otherwise auto-create the topic with the broker
 * default of one partition. A later partition increase is invisible to an already
 * running consumer for up to metadata.max.age.ms (5 minutes by default), which stalled
 * indexing on the first local run. Whoever starts first now creates the topic with the
 * final shape, and a no-op declaration from the second service changes nothing.
 */
@Configuration
public class KafkaTopicConfig {

    public static final String DOCUMENT_CREATED_TOPIC = "docmind.document-created";

    @Bean
    public NewTopic documentCreatedTopic(
            @Value("${docmind.topics.document-created:" + DOCUMENT_CREATED_TOPIC + "}") String topic) {
        // One replica: local development runs a single broker.
        return TopicBuilder.name(topic).partitions(3).replicas(1).build();
    }
}
