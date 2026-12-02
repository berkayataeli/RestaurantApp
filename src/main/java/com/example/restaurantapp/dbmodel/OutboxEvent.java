package com.example.restaurantapp.dbmodel;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "OUTBOX_EVENT")
@Getter
@Setter
@NoArgsConstructor
public class OutboxEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "outbox_event_seq")
    @SequenceGenerator(name = "outbox_event_seq", sequenceName = "outbox_event_seq", allocationSize = 50)
    @Column(name = "ID")
    private Long id;

    @Column(name = "AGGREGATE_ID", nullable = false)
    private Long aggregateId;

    /** Kafka record key: the restaurant id, so each restaurant's events stay ordered on one partition. */
    @Column(name = "PARTITION_KEY", nullable = false, length = 64)
    private String partitionKey;

    @Column(name = "EVENT_TYPE", nullable = false, length = 64)
    private String eventType;

    @Column(name = "PAYLOAD", nullable = false, length = 4000)
    private String payload;

    @Column(name = "CREATED_AT", nullable = false)
    private Instant createdAt;

    @Column(name = "PUBLISHED_AT")
    private Instant publishedAt;
}
