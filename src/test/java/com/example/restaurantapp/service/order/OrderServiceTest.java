package com.example.restaurantapp.service.order;

import com.example.restaurantapp.dataaccess.*;
import com.example.restaurantapp.dbmodel.Food;
import com.example.restaurantapp.dbmodel.OrderItem;
import com.example.restaurantapp.dbmodel.Orders;
import com.example.restaurantapp.enums.OrderStatus;
import com.example.restaurantapp.event.OrderEvent;
import com.example.restaurantapp.event.OutboxWriter;
import com.example.restaurantapp.exception.IllegalStatusTransitionException;
import com.example.restaurantapp.exception.ResourceNotFoundException;
import com.example.restaurantapp.exception.UnprocessableRequestException;
import com.example.restaurantapp.request.CreateOrderRequest;
import com.example.restaurantapp.security.CurrentUser;
import com.example.restaurantapp.security.Role;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.PlatformTransactionManager;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-01T12:00:00Z");
    private static final CurrentUser JOHN = new CurrentUser(1L, "john", Role.CUSTOMER, 7L, null);
    private static final CurrentUser OTHER_CUSTOMER = new CurrentUser(2L, "jane", Role.CUSTOMER, 8L, null);
    private static final CurrentUser ROMA = new CurrentUser(3L, "roma", Role.RESTAURANT, null, 1L);
    private static final CurrentUser GRILL = new CurrentUser(4L, "grill", Role.RESTAURANT, null, 2L);

    @Mock
    private OrdersRepository ordersRepository;
    @Mock
    private OrderItemRepository orderItemRepository;
    @Mock
    private CustomerRepository customerRepository;
    @Mock
    private RestaurantRepository restaurantRepository;
    @Mock
    private FoodRepository foodRepository;
    @Mock
    private OutboxWriter outboxWriter;
    @Mock
    private PlatformTransactionManager transactionManager;
    @Captor
    private ArgumentCaptor<List<OrderItem>> itemsCaptor;
    @Captor
    private ArgumentCaptor<OrderEvent> eventCaptor;

    private OrderService orderService;

    @BeforeEach
    void setUp() {
        orderService = new OrderService(ordersRepository, orderItemRepository, customerRepository,
                restaurantRepository, foodRepository, outboxWriter, transactionManager, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void createOrderMergesDuplicateLinesSnapshotsPricesAndWritesEvent() {
        givenValidRestaurantCustomerAndFoods();

        CreateOrderResult result = orderService.createOrder(JOHN, request(), null);

        assertThat(result.replayed()).isFalse();
        assertThat(result.response().orderId()).isEqualTo(100L);
        assertThat(result.response().status()).isEqualTo(OrderStatus.PREPARING);
        assertThat(result.response().totalAmount()).isEqualByComparingTo("31.00"); // 2 x 12.50 + 2 x 3.00

        verify(orderItemRepository).saveAll(itemsCaptor.capture());
        assertThat(itemsCaptor.getValue())
                .extracting(OrderItem::getOrderId, OrderItem::getFoodId, OrderItem::getQuantity, OrderItem::getUnitPrice)
                .containsExactly(
                        Tuple.tuple(100L, 10L, 2, new BigDecimal("12.50")),
                        Tuple.tuple(100L, 11L, 2, new BigDecimal("3.00")));

        verify(outboxWriter).write(eventCaptor.capture());
        assertThat(eventCaptor.getValue().type()).isEqualTo(OrderEvent.Type.ORDER_CREATED);
        assertThat(eventCaptor.getValue().customerId()).isEqualTo(7L);
    }

    @Test
    void retryWithSameIdempotencyKeyReturnsOriginalOrder() {
        Orders existing = order(OrderStatus.PREPARING);
        existing.setTotalAmount(new BigDecimal("31.00"));
        existing.setIdempotencyKey("key-12345");
        existing.setRequestHash(OrderService.requestHash(1L, new java.util.TreeMap<>(java.util.Map.of(10L, 2, 11L, 2))));
        when(ordersRepository.findByCustomerIdAndIdempotencyKey(7L, "key-12345")).thenReturn(Optional.of(existing));

        CreateOrderResult result = orderService.createOrder(JOHN, request(), "key-12345");

        assertThat(result.replayed()).isTrue();
        assertThat(result.response().orderId()).isEqualTo(100L);
        verify(ordersRepository, never()).save(any());
        verifyNoInteractions(outboxWriter);
    }

    @Test
    void reusingIdempotencyKeyForDifferentRequestIsRejected() {
        Orders existing = order(OrderStatus.PREPARING);
        existing.setIdempotencyKey("key-12345");
        existing.setRequestHash("hash-of-another-request");
        when(ordersRepository.findByCustomerIdAndIdempotencyKey(7L, "key-12345")).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> orderService.createOrder(JOHN, request(), "key-12345"))
                .isInstanceOf(UnprocessableRequestException.class);
        verify(ordersRepository, never()).save(any());
    }

    @Test
    void requestHashIgnoresLineOrderAndSplitting() {
        // {10:2, 11:2} however the client listed it
        String a = OrderService.requestHash(1L, new java.util.TreeMap<>(java.util.Map.of(10L, 2, 11L, 2)));
        String b = OrderService.requestHash(1L, new java.util.TreeMap<>(java.util.Map.of(11L, 2, 10L, 2)));
        String other = OrderService.requestHash(2L, new java.util.TreeMap<>(java.util.Map.of(10L, 2, 11L, 2)));
        assertThat(a).isEqualTo(b).isNotEqualTo(other);
    }

    @Test
    void onlyCustomersCanOrder() {
        assertThatThrownBy(() -> orderService.createOrder(ROMA, request(), null))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(ordersRepository);
    }

    @Test
    void createOrderRejectsFoodsNotAvailableAtRestaurant() {
        when(restaurantRepository.existsByRestaurantIdAndActiveTrue(1L)).thenReturn(true);
        when(customerRepository.existsById(7L)).thenReturn(true);
        when(foodRepository.findByRestaurantIdAndActiveTrueAndFoodIdIn(eq(1L), any()))
                .thenReturn(List.of(food(10L, "12.50")));

        assertThatThrownBy(() -> orderService.createOrder(JOHN, new CreateOrderRequest(1L, List.of(
                new CreateOrderRequest.OrderLine(10L, 1),
                new CreateOrderRequest.OrderLine(99L, 1))), null))
                .isInstanceOf(UnprocessableRequestException.class)
                .hasMessageContaining("99");
        verify(ordersRepository, never()).save(any());
        verifyNoInteractions(orderItemRepository, outboxWriter);
    }

    @Test
    void createOrderRejectsUnknownRestaurant() {
        when(restaurantRepository.existsByRestaurantIdAndActiveTrue(1L)).thenReturn(false);

        assertThatThrownBy(() -> orderService.createOrder(JOHN, request(), null))
                .isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(outboxWriter);
    }

    @Test
    void restaurantMovesItsOwnOrderForward() {
        Orders order = order(OrderStatus.PREPARING);
        when(ordersRepository.findById(100L)).thenReturn(Optional.of(order));

        orderService.updateOrderStatus(ROMA, 100L, OrderStatus.DELIVERING);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.DELIVERING);
        assertThat(order.getUpdatedTime()).isEqualTo(NOW);
        verify(customerRepository, never()).incrementNumberOfOrder(anyLong());
        verify(outboxWriter).write(eventCaptor.capture());
        assertThat(eventCaptor.getValue().previousStatus()).isEqualTo(OrderStatus.PREPARING);
    }

    @Test
    void deliveredIncrementsCustomerOrderCount() {
        when(ordersRepository.findById(100L)).thenReturn(Optional.of(order(OrderStatus.DELIVERING)));

        orderService.updateOrderStatus(ROMA, 100L, OrderStatus.DELIVERED);

        verify(customerRepository).incrementNumberOfOrder(7L);
    }

    @Test
    void otherRestaurantsAndCustomersGetNotFound() {
        when(ordersRepository.findById(100L)).thenReturn(Optional.of(order(OrderStatus.PREPARING)));

        assertThatThrownBy(() -> orderService.updateOrderStatus(GRILL, 100L, OrderStatus.DELIVERING))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> orderService.updateOrderStatus(OTHER_CUSTOMER, 100L, OrderStatus.CANCELLED))
                .isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(outboxWriter);
    }

    @Test
    void customerCanOnlyCancelOwnOrderWhilePreparing() {
        Orders order = order(OrderStatus.PREPARING);
        when(ordersRepository.findById(100L)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.updateOrderStatus(JOHN, 100L, OrderStatus.DELIVERING))
                .isInstanceOf(AccessDeniedException.class);

        orderService.updateOrderStatus(JOHN, 100L, OrderStatus.CANCELLED);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
    }

    @Test
    void customerCannotCancelOnceOnTheWay() {
        when(ordersRepository.findById(100L)).thenReturn(Optional.of(order(OrderStatus.DELIVERING)));

        assertThatThrownBy(() -> orderService.updateOrderStatus(JOHN, 100L, OrderStatus.CANCELLED))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void illegalTransitionIsRejected() {
        Orders order = order(OrderStatus.CANCELLED);
        when(ordersRepository.findById(100L)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.updateOrderStatus(ROMA, 100L, OrderStatus.DELIVERED))
                .isInstanceOf(IllegalStatusTransitionException.class);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        verifyNoInteractions(outboxWriter);
    }

    private void givenValidRestaurantCustomerAndFoods() {
        when(restaurantRepository.existsByRestaurantIdAndActiveTrue(1L)).thenReturn(true);
        when(customerRepository.existsById(7L)).thenReturn(true);
        when(foodRepository.findByRestaurantIdAndActiveTrueAndFoodIdIn(eq(1L), any()))
                .thenReturn(List.of(food(10L, "12.50"), food(11L, "3.00")));
        when(ordersRepository.save(any(Orders.class))).thenAnswer(inv -> {
            Orders o = inv.getArgument(0);
            o.setOrderId(100L);
            return o;
        });
    }

    private static CreateOrderRequest request() {
        return new CreateOrderRequest(1L, List.of(
                new CreateOrderRequest.OrderLine(10L, 1),
                new CreateOrderRequest.OrderLine(11L, 2),
                new CreateOrderRequest.OrderLine(10L, 1)));
    }

    private static Food food(Long id, String price) {
        Food food = new Food();
        food.setFoodId(id);
        food.setRestaurantId(1L);
        food.setPrice(new BigDecimal(price));
        return food;
    }

    private static Orders order(OrderStatus status) {
        Orders order = new Orders();
        order.setOrderId(100L);
        order.setRestaurantId(1L);
        order.setCustomerId(7L);
        order.setStatus(status);
        order.setCreatedTime(NOW.minusSeconds(600));
        return order;
    }
}
