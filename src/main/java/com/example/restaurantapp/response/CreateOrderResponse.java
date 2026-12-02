package com.example.restaurantapp.response;

import com.example.restaurantapp.enums.OrderStatus;

import java.math.BigDecimal;

public record CreateOrderResponse(Long orderId, OrderStatus status, BigDecimal totalAmount) {
}
