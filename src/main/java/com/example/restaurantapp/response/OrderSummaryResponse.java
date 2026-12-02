package com.example.restaurantapp.response;

import com.example.restaurantapp.enums.OrderStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record OrderSummaryResponse(
        Long orderId,
        Long restaurantId,
        OrderStatus status,
        Instant createdTime,
        Instant updatedTime,
        CustomerInfo customer,
        List<OrderItemResponse> items,
        BigDecimal totalAmount
) {
}
