package com.example.restaurantapp.dto;

import com.example.restaurantapp.enums.OrderStatus;

import java.time.Instant;

/** Order + customer columns needed by the detail endpoint, loaded in one join query. */
public record OrderHeaderView(
        Long orderId,
        Long restaurantId,
        OrderStatus status,
        Instant createdTime,
        Instant updatedTime,
        Long customerId,
        String customerName,
        String customerSurname,
        String phoneNumber,
        String address,
        int customerOrderCount
) {
}
