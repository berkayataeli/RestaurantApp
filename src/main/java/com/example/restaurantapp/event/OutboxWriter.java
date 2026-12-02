package com.example.restaurantapp.event;

import com.example.restaurantapp.dataaccess.OutboxEventRepository;
import com.example.restaurantapp.dbmodel.OutboxEvent;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

/**
 * Stores an event in the outbox table inside the caller's transaction, so the event
 * exists if and only if the order change was committed. Publishing to Kafka happens
 * later in {@link OutboxRelay}; the request thread never waits on the broker.
 */
@Component
@RequiredArgsConstructor
public class OutboxWriter {

    private final OutboxEventRepository outboxEventRepository;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    @Transactional(propagation = Propagation.MANDATORY)
    public void write(OrderEvent event) {
        OutboxEvent outboxEvent = new OutboxEvent();
        outboxEvent.setAggregateId(event.orderId());
        outboxEvent.setPartitionKey(String.valueOf(event.restaurantId()));
        outboxEvent.setEventType(event.type().name());
        outboxEvent.setPayload(toJson(event));
        outboxEvent.setCreatedAt(clock.instant());
        outboxEventRepository.save(outboxEvent);
    }

    private String toJson(OrderEvent event) {
        try {
            return objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot serialize " + event.type(), e);
        }
    }
}
