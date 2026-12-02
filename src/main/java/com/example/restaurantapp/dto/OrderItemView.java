package com.example.restaurantapp.dto;

import java.math.BigDecimal;

public record OrderItemView(
        Long orderId,
        Long foodId,
        String name,
        int quantity,
        BigDecimal unitPrice
) {
}
