package com.example.restaurantapp.event;

import com.example.restaurantapp.dbmodel.OutboxEvent;

import java.util.concurrent.CompletableFuture;

/** Sends one outbox event to the message broker. Returns immediately; completion is asynchronous. */
public interface OrderEventPublisher {

    CompletableFuture<?> publish(OutboxEvent event);
}
