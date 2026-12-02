package com.example.restaurantapp.event;

import com.example.restaurantapp.dbmodel.Orders;
import com.example.restaurantapp.enums.OrderStatus;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Integration event published to the {@code order-events} topic.
 * Consumers (restaurant tablets, courier dispatch, notifications, analytics) must be
 * idempotent: delivery is at-least-once, de-duplicate on the {@code eventId} header.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record OrderEvent(
        Type type,
        Long orderId,
        Long restaurantId,
        Long customerId,
        OrderStatus status,
        OrderStatus previousStatus,
        BigDecimal totalAmount,
        Instant occurredAt
) {

    public enum Type {
        ORDER_CREATED,
        ORDER_STATUS_CHANGED
    }

    public static OrderEvent created(Orders order, BigDecimal totalAmount) {
        return new OrderEvent(Type.ORDER_CREATED, order.getOrderId(), order.getRestaurantId(), order.getCustomerId(),
                order.getStatus(), null, totalAmount, order.getCreatedTime());
    }

    public static OrderEvent statusChanged(Orders order, OrderStatus previousStatus) {
        return new OrderEvent(Type.ORDER_STATUS_CHANGED, order.getOrderId(), order.getRestaurantId(), order.getCustomerId(),
                order.getStatus(), previousStatus, null, order.getUpdatedTime());
    }
}
