package com.example.restaurantapp.event;

import com.example.restaurantapp.dataaccess.OutboxEventRepository;
import com.example.restaurantapp.dbmodel.OutboxEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Moves committed outbox events to the broker on a background scheduler thread.
 * Each batch is sent without waiting per record, so the Kafka producer can pipeline and
 * compress them; only then are the acknowledgements collected. Failed events stay
 * unpublished and are retried on the next run (at-least-once delivery).
 */
@Slf4j
@Component
public class OutboxRelay {

    private static final long SEND_TIMEOUT_MS = 10_000;

    private final OutboxEventRepository outboxEventRepository;
    private final OrderEventPublisher publisher;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;
    private final int batchSize;
    private final Duration retention;

    public OutboxRelay(OutboxEventRepository outboxEventRepository,
                       OrderEventPublisher publisher,
                       TransactionTemplate transactionTemplate,
                       Clock clock,
                       @Value("${app.outbox.relay.batch-size:200}") int batchSize,
                       @Value("${app.outbox.cleanup.retention-hours:72}") long retentionHours) {
        this.outboxEventRepository = outboxEventRepository;
        this.publisher = publisher;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
        this.batchSize = batchSize;
        this.retention = Duration.ofHours(retentionHours);
    }

    @Scheduled(fixedDelayString = "${app.outbox.relay.interval-ms:500}")
    public void relay() {
        // Keep draining while full batches come back, so a backlog clears without waiting for the next tick.
        Integer published;
        do {
            published = transactionTemplate.execute(status -> relayBatch());
        } while (published != null && published == batchSize);
    }

    int relayBatch() {
        List<OutboxEvent> batch = outboxEventRepository.claimUnpublished(Limit.of(batchSize));
        if (batch.isEmpty()) {
            return 0;
        }
        List<CompletableFuture<?>> acks = batch.stream().<CompletableFuture<?>>map(publisher::publish).toList();

        Instant now = clock.instant();
        int published = 0;
        for (int i = 0; i < batch.size(); i++) {
            OutboxEvent event = batch.get(i);
            try {
                acks.get(i).get(SEND_TIMEOUT_MS, TimeUnit.MILLISECONDS);
                event.setPublishedAt(now);
                published++;
            } catch (ExecutionException | TimeoutException e) {
                log.warn("Publishing outbox event {} failed, will retry: {}", event.getId(), e.toString());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        if (published < batch.size()) {
            log.warn("Outbox relay published {}/{} events", published, batch.size());
        }
        return published;
    }

    @Scheduled(cron = "${app.outbox.cleanup.cron:0 15 * * * *}")
    public void cleanup() {
        Instant before = clock.instant().minus(retention);
        Integer deleted = transactionTemplate.execute(status -> outboxEventRepository.deletePublishedBefore(before));
        log.info("Outbox cleanup removed {} published events older than {}", deleted, before);
    }
}
