package com.example.restaurantapp.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
@ConditionalOnProperty(name = "app.kafka.enabled", havingValue = "true")
public class KafkaConfig {

    /**
     * Partition count bounds consumer parallelism; events are keyed by restaurant id,
     * so it can be sized for many restaurants independently of how many there are.
     */
    @Bean
    public NewTopic orderEventsTopic(@Value("${app.kafka.topic.order-events}") String name,
                                     @Value("${app.kafka.topic.partitions:24}") int partitions,
                                     @Value("${app.kafka.topic.replicas:3}") int replicas) {
        return TopicBuilder.name(name)
                .partitions(partitions)
                .replicas(replicas)
                .config("min.insync.replicas", String.valueOf(Math.max(1, replicas - 1)))
                .build();
    }
}
