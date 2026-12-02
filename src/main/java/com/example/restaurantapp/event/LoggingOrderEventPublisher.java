package com.example.restaurantapp.event;

import com.example.restaurantapp.dbmodel.OutboxEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.concurrent.CompletableFuture;

/** Local development fallback when no Kafka broker is available. */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.kafka.enabled", havingValue = "false", matchIfMissing = true)
public class LoggingOrderEventPublisher implements OrderEventPublisher {

    @Override
    public CompletableFuture<?> publish(OutboxEvent event) {
        log.debug("Kafka disabled, event {} [{}] key={} payload={}",
                event.getId(), event.getEventType(), event.getPartitionKey(), event.getPayload());
        return CompletableFuture.completedFuture(null);
    }
}
