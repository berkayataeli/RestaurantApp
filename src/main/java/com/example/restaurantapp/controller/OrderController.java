package com.example.restaurantapp.controller;

import com.example.restaurantapp.request.CreateOrderRequest;
import com.example.restaurantapp.request.OrderSearchRequest;
import com.example.restaurantapp.request.UpdateOrderStatusRequest;
import com.example.restaurantapp.response.CreateOrderResponse;
import com.example.restaurantapp.response.OrderDetailResponse;
import com.example.restaurantapp.response.OrderSummaryResponse;
import com.example.restaurantapp.response.PageResponse;
import com.example.restaurantapp.security.CurrentUser;
import com.example.restaurantapp.service.order.CreateOrderResult;
import com.example.restaurantapp.service.order.OrderQueryService;
import com.example.restaurantapp.service.order.OrderService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/orders")
public class OrderController {

    static final String IDEMPOTENCY_KEY = "Idempotency-Key";
    static final String IDEMPOTENT_REPLAYED = "Idempotent-Replayed";

    private final OrderService orderService;
    private final OrderQueryService orderQueryService;

    /**
     * 201 for a new order. A retry with the same {@code Idempotency-Key} returns 200 with the
     * original order and {@code Idempotent-Replayed: true}; the same key with a different body is 422.
     */
    @PostMapping
    public ResponseEntity<CreateOrderResponse> createOrder(
            CurrentUser user,
            @RequestHeader(name = IDEMPOTENCY_KEY, required = false)
            @Size(min = 8, max = 64) @Pattern(regexp = "[A-Za-z0-9_-]+") String idempotencyKey,
            @Valid @RequestBody CreateOrderRequest request) {
        CreateOrderResult result = orderService.createOrder(user, request, idempotencyKey);
        CreateOrderResponse body = result.response();
        if (result.replayed()) {
            return ResponseEntity.ok().header(IDEMPOTENT_REPLAYED, "true").body(body);
        }
        return ResponseEntity.created(URI.create("/api/orders/" + body.orderId())).body(body);
    }

    @GetMapping("/{orderId}")
    public OrderDetailResponse getOrder(CurrentUser user, @PathVariable @Positive Long orderId) {
        return orderQueryService.getDetail(user, orderId);
    }

    /**
     * e.g. {@code GET /api/orders?status=PREPARING&page=0&size=20}. Customers see their own
     * orders and restaurants their own; admins must pass restaurantId or customerId.
     */
    @GetMapping
    public PageResponse<OrderSummaryResponse> search(CurrentUser user, @Valid OrderSearchRequest request) {
        return orderQueryService.search(user, request);
    }

    @PatchMapping("/{orderId}/status")
    public ResponseEntity<Void> updateStatus(CurrentUser user, @PathVariable @Positive Long orderId,
                                             @Valid @RequestBody UpdateOrderStatusRequest request) {
        orderService.updateOrderStatus(user, orderId, request.status());
        return ResponseEntity.noContent().build();
    }
}
