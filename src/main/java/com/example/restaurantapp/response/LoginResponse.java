package com.example.restaurantapp.response;

public record LoginResponse(String accessToken, String tokenType, long expiresIn) {
}
