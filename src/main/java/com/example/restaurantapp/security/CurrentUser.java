package com.example.restaurantapp.security;

import org.springframework.security.oauth2.jwt.Jwt;

/**
 * The authenticated caller, read from the validated JWT. Who the caller is and which
 * customer / restaurant they act for comes only from here, never from request parameters.
 */
public record CurrentUser(Long userId, String username, Role role, Long customerId, Long restaurantId) {

    static final String CLAIM_USER_ID = "uid";
    static final String CLAIM_ROLE = "role";
    static final String CLAIM_CUSTOMER_ID = "customerId";
    static final String CLAIM_RESTAURANT_ID = "restaurantId";

    public static CurrentUser from(Jwt jwt) {
        return new CurrentUser(
                longClaim(jwt, CLAIM_USER_ID),
                jwt.getSubject(),
                Role.valueOf(jwt.getClaimAsString(CLAIM_ROLE)),
                longClaim(jwt, CLAIM_CUSTOMER_ID),
                longClaim(jwt, CLAIM_RESTAURANT_ID));
    }

    public boolean isAdmin() {
        return role == Role.ADMIN;
    }

    public boolean isCustomer() {
        return role == Role.CUSTOMER;
    }

    public boolean isRestaurant() {
        return role == Role.RESTAURANT;
    }

    /** Admins, the restaurant that received the order, and the customer who placed it. */
    public boolean canSeeOrder(Long orderRestaurantId, Long orderCustomerId) {
        return isAdmin()
                || (isRestaurant() && restaurantId != null && restaurantId.equals(orderRestaurantId))
                || (isCustomer() && customerId != null && customerId.equals(orderCustomerId));
    }

    /** Admins and the restaurant's own staff. */
    public boolean canManageRestaurant(Long targetRestaurantId) {
        return isAdmin() || (isRestaurant() && restaurantId != null && restaurantId.equals(targetRestaurantId));
    }

    private static Long longClaim(Jwt jwt, String name) {
        Object value = jwt.getClaim(name);
        return value instanceof Number number ? number.longValue() : null;
    }
}
