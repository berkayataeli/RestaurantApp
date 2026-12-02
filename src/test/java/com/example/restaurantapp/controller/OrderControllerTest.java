package com.example.restaurantapp.controller;

import com.example.restaurantapp.enums.OrderStatus;
import com.example.restaurantapp.exception.IllegalStatusTransitionException;
import com.example.restaurantapp.exception.ResourceNotFoundException;
import com.example.restaurantapp.response.CreateOrderResponse;
import com.example.restaurantapp.security.CurrentUser;
import com.example.restaurantapp.security.Role;
import com.example.restaurantapp.security.SecurityConfig;
import com.example.restaurantapp.service.order.CreateOrderResult;
import com.example.restaurantapp.service.order.OrderQueryService;
import com.example.restaurantapp.service.order.OrderService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(OrderController.class)
@Import(SecurityConfig.class)
class OrderControllerTest {

    private static final CurrentUser JOHN = new CurrentUser(1L, "john", Role.CUSTOMER, 7L, null);
    private static final CurrentUser ROMA = new CurrentUser(3L, "roma", Role.RESTAURANT, null, 1L);

    private static final String ORDER_BODY = """
            {"restaurantId":1,"items":[{"foodId":1,"quantity":2}]}
            """;

    @Autowired
    private MockMvc mockMvc;
    @MockitoBean
    private OrderService orderService;
    @MockitoBean
    private OrderQueryService orderQueryService;

    @Test
    void anonymousCallsAreRejected() throws Exception {
        mockMvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON).content(ORDER_BODY))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/orders/1")).andExpect(status().isUnauthorized());
        verifyNoInteractions(orderService, orderQueryService);
    }

    @Test
    void onlyCustomersMayPostOrders() throws Exception {
        mockMvc.perform(post("/api/orders").with(as(ROMA)).contentType(MediaType.APPLICATION_JSON).content(ORDER_BODY))
                .andExpect(status().isForbidden());
        verifyNoInteractions(orderService);
    }

    @Test
    void createOrderReturns201WithLocationForTheAuthenticatedCustomer() throws Exception {
        when(orderService.createOrder(eq(JOHN), any(), isNull())).thenReturn(new CreateOrderResult(
                new CreateOrderResponse(42L, OrderStatus.PREPARING, new BigDecimal("12.50")), false));

        mockMvc.perform(post("/api/orders").with(as(JOHN)).contentType(MediaType.APPLICATION_JSON).content(ORDER_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/orders/42"))
                .andExpect(jsonPath("$.orderId").value(42));
    }

    @Test
    void idempotentReplayReturns200WithHeader() throws Exception {
        when(orderService.createOrder(eq(JOHN), any(), eq("retry-key-1"))).thenReturn(new CreateOrderResult(
                new CreateOrderResponse(42L, OrderStatus.PREPARING, new BigDecimal("12.50")), true));

        mockMvc.perform(post("/api/orders").with(as(JOHN)).header("Idempotency-Key", "retry-key-1")
                        .contentType(MediaType.APPLICATION_JSON).content(ORDER_BODY))
                .andExpect(status().isOk())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andExpect(jsonPath("$.orderId").value(42));
    }

    @Test
    void malformedIdempotencyKeyIs400() throws Exception {
        mockMvc.perform(post("/api/orders").with(as(JOHN)).header("Idempotency-Key", "bad key!")
                        .contentType(MediaType.APPLICATION_JSON).content(ORDER_BODY))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(orderService);
    }

    @Test
    void createOrderValidatesBody() throws Exception {
        mockMvc.perform(post("/api/orders").with(as(JOHN)).contentType(MediaType.APPLICATION_JSON).content("""
                        {"restaurantId":1,"items":[{"foodId":1,"quantity":0}]}
                        """))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/orders").with(as(JOHN)).contentType(MediaType.APPLICATION_JSON).content("""
                        {"items":[]}
                        """))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(orderService);
    }

    @Test
    void searchValidatesPaging() throws Exception {
        mockMvc.perform(get("/api/orders").with(as(ROMA)).param("size", "1000"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/orders").with(as(ROMA)).param("status", "LOST"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(orderQueryService);
    }

    @Test
    void detailMapsNotFoundTo404() throws Exception {
        when(orderQueryService.getDetail(ROMA, 9L)).thenThrow(ResourceNotFoundException.order(9L));

        mockMvc.perform(get("/api/orders/9").with(as(ROMA)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Order not found: 9"));
    }

    @Test
    void illegalTransitionMapsTo409() throws Exception {
        doThrow(new IllegalStatusTransitionException(OrderStatus.DELIVERED, OrderStatus.CANCELLED))
                .when(orderService).updateOrderStatus(ROMA, 5L, OrderStatus.CANCELLED);

        mockMvc.perform(patch("/api/orders/5/status").with(as(ROMA)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"cancelled\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void updateStatusReturns204() throws Exception {
        mockMvc.perform(patch("/api/orders/5/status").with(as(ROMA)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DELIVERING\"}"))
                .andExpect(status().isNoContent());
        verify(orderService).updateOrderStatus(ROMA, 5L, OrderStatus.DELIVERING);
    }

    static RequestPostProcessor as(CurrentUser user) {
        return jwt().jwt(j -> {
                    j.subject(user.username()).claim("uid", user.userId()).claim("role", user.role().name());
                    if (user.customerId() != null) j.claim("customerId", user.customerId());
                    if (user.restaurantId() != null) j.claim("restaurantId", user.restaurantId());
                })
                .authorities(new SimpleGrantedAuthority("ROLE_" + user.role().name()));
    }
}
