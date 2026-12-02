package com.example.restaurantapp.response;

import com.example.restaurantapp.enums.OrderPriorityEnum;
import com.example.restaurantapp.enums.OrderStatus;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record OrderDetailResponse(
        Long orderId,
        Long restaurantId,
        OrderStatus status,
        Instant createdTime,
        Instant updatedTime,
        CustomerInfo customer,
        List<OrderItemResponse> items,
        BigDecimal totalAmount,
        // Restaurant view only
        Integer customerOrderCount,
        OrderPriorityEnum priority
) {
}
