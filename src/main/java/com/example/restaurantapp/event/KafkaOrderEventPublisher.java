package com.example.restaurantapp.event;

import com.example.restaurantapp.dbmodel.OutboxEvent;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;

@Component
@ConditionalOnProperty(name = "app.kafka.enabled", havingValue = "true")
public class KafkaOrderEventPublisher implements OrderEventPublisher {

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final String topic;

    public KafkaOrderEventPublisher(KafkaTemplate<String, String> kafkaTemplate,
                                    @Value("${app.kafka.topic.order-events}") String topic) {
        this.kafkaTemplate = kafkaTemplate;
        this.topic = topic;
    }

    @Override
    public CompletableFuture<?> publish(OutboxEvent event) {
        // Keyed by restaurant: all events of one restaurant land on the same partition, in order,
        // while different restaurants are spread over partitions and consumed in parallel.
        ProducerRecord<String, String> producerRecord = new ProducerRecord<>(topic, event.getPartitionKey(), event.getPayload());
        producerRecord.headers()
                .add("eventId", String.valueOf(event.getId()).getBytes(StandardCharsets.UTF_8))
                .add("eventType", event.getEventType().getBytes(StandardCharsets.UTF_8));
        return kafkaTemplate.send(producerRecord);
    }
}
