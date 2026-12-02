package com.example.restaurantapp.exception;

public class ResourceNotFoundException extends RuntimeException {

    public ResourceNotFoundException(String message) {
        super(message);
    }

    public static ResourceNotFoundException order(Long orderId) {
        return new ResourceNotFoundException("Order not found: " + orderId);
    }

    public static ResourceNotFoundException customer(Long customerId) {
        return new ResourceNotFoundException("Customer not found: " + customerId);
    }

    public static ResourceNotFoundException restaurant(Long restaurantId) {
        return new ResourceNotFoundException("Restaurant not found or inactive: " + restaurantId);
    }

    public static ResourceNotFoundException menu(Long restaurantId, Object dayOfWeek) {
        return new ResourceNotFoundException("Menu not found for restaurant " + restaurantId + " on " + dayOfWeek);
    }
}
