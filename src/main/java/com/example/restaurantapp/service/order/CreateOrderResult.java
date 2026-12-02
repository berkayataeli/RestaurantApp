package com.example.restaurantapp.service.order;

import com.example.restaurantapp.response.CreateOrderResponse;

/** @param replayed true when an earlier order with the same Idempotency-Key was returned */
public record CreateOrderResult(CreateOrderResponse response, boolean replayed) {
}
