package com.example.restaurantapp.service.order;

import com.example.restaurantapp.dataaccess.CustomerRepository;
import com.example.restaurantapp.dataaccess.FoodRepository;
import com.example.restaurantapp.dataaccess.OrderItemRepository;
import com.example.restaurantapp.dataaccess.OrdersRepository;
import com.example.restaurantapp.dataaccess.RestaurantRepository;
import com.example.restaurantapp.dbmodel.Food;
import com.example.restaurantapp.dbmodel.OrderItem;
import com.example.restaurantapp.dbmodel.Orders;
import com.example.restaurantapp.enums.OrderStatus;
import com.example.restaurantapp.event.OrderEvent;
import com.example.restaurantapp.event.OutboxWriter;
import com.example.restaurantapp.exception.IllegalStatusTransitionException;
import com.example.restaurantapp.exception.UnprocessableRequestException;
import com.example.restaurantapp.exception.ResourceNotFoundException;
import com.example.restaurantapp.request.CreateOrderRequest;
import com.example.restaurantapp.response.CreateOrderResponse;
import com.example.restaurantapp.security.CurrentUser;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Write side of orders: creation and status changes. */
@Slf4j
@Service
public class OrderService {

    private final OrdersRepository ordersRepository;
    private final OrderItemRepository orderItemRepository;
    private final CustomerRepository customerRepository;
    private final RestaurantRepository restaurantRepository;
    private final FoodRepository foodRepository;
    private final OutboxWriter outboxWriter;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public OrderService(OrdersRepository ordersRepository, OrderItemRepository orderItemRepository,
                        CustomerRepository customerRepository, RestaurantRepository restaurantRepository,
                        FoodRepository foodRepository, OutboxWriter outboxWriter,
                        PlatformTransactionManager transactionManager, Clock clock) {
        this.ordersRepository = ordersRepository;
        this.orderItemRepository = orderItemRepository;
        this.customerRepository = customerRepository;
        this.restaurantRepository = restaurantRepository;
        this.foodRepository = foodRepository;
        this.outboxWriter = outboxWriter;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    /**
     * Creates an order for the authenticated customer.
     *
     * <p>With an Idempotency-Key, a retry of the same request returns the original order instead
     * of creating a second one. If two retries race, the unique index on (customer, key) rejects
     * the slower insert, and that caller gets the winner's order.
     */
    public CreateOrderResult createOrder(CurrentUser user, CreateOrderRequest request, String idempotencyKey) {
        if (!user.isCustomer() || user.customerId() == null) {
            throw new AccessDeniedException("Only customers can place orders");
        }
        Long customerId = user.customerId();
        // Same food listed twice -> one line with the summed quantity; sorted for a stable request hash.
        Map<Long, Integer> quantities = request.items().stream()
                .collect(Collectors.toMap(CreateOrderRequest.OrderLine::foodId,
                        CreateOrderRequest.OrderLine::quantity, Integer::sum, TreeMap::new));
        String requestHash = idempotencyKey == null ? null : requestHash(request.restaurantId(), quantities);

        try {
            return transactionTemplate.execute(status -> {
                Optional<CreateOrderResult> replay = findReplay(customerId, idempotencyKey, requestHash);
                return replay.orElseGet(() -> new CreateOrderResult(
                        insertOrder(customerId, request.restaurantId(), quantities, idempotencyKey, requestHash), false));
            });
        } catch (DataIntegrityViolationException e) {
            if (idempotencyKey == null) {
                throw e;
            }
            // Lost the race against a concurrent request with the same key: return its order.
            return transactionTemplate.execute(status -> findReplay(customerId, idempotencyKey, requestHash))
                    .orElseThrow(() -> e);
        }
    }

    private Optional<CreateOrderResult> findReplay(Long customerId, String idempotencyKey, String requestHash) {
        if (idempotencyKey == null) {
            return Optional.empty();
        }
        return ordersRepository.findByCustomerIdAndIdempotencyKey(customerId, idempotencyKey).map(existing -> {
            if (!existing.getRequestHash().equals(requestHash)) {
                throw new UnprocessableRequestException("Idempotency-Key '" + idempotencyKey + "' was already used for a different order request");
            }
            log.info("Idempotent replay of order {} for customer {}", existing.getOrderId(), customerId);
            return new CreateOrderResult(toResponse(existing), true);
        });
    }

    private CreateOrderResponse insertOrder(Long customerId, Long restaurantId, Map<Long, Integer> quantities,
                                            String idempotencyKey, String requestHash) {
        if (!restaurantRepository.existsByRestaurantIdAndActiveTrue(restaurantId)) {
            throw ResourceNotFoundException.restaurant(restaurantId);
        }
        if (!customerRepository.existsById(customerId)) {
            throw ResourceNotFoundException.customer(customerId);
        }

        Map<Long, Food> foods = foodRepository
                .findByRestaurantIdAndActiveTrueAndFoodIdIn(restaurantId, quantities.keySet())
                .stream().collect(Collectors.toMap(Food::getFoodId, Function.identity()));
        List<Long> unavailable = quantities.keySet().stream().filter(id -> !foods.containsKey(id)).toList();
        if (!unavailable.isEmpty()) {
            throw new UnprocessableRequestException("Foods not available at restaurant " + restaurantId + ": " + unavailable);
        }

        BigDecimal total = quantities.entrySet().stream()
                .map(e -> foods.get(e.getKey()).getPrice().multiply(BigDecimal.valueOf(e.getValue())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Orders order = new Orders();
        order.setRestaurantId(restaurantId);
        order.setCustomerId(customerId);
        order.setStatus(OrderStatus.PREPARING);
        order.setCreatedTime(clock.instant());
        order.setTotalAmount(total);
        order.setIdempotencyKey(idempotencyKey);
        order.setRequestHash(requestHash);
        // The id comes from the pooled sequence at persist time: no read-back query,
        // and no race with other orders of the same customer.
        ordersRepository.save(order);

        List<OrderItem> items = quantities.entrySet().stream()
                .map(e -> toOrderItem(order.getOrderId(), foods.get(e.getKey()), e.getValue()))
                .toList();
        orderItemRepository.saveAll(items);

        outboxWriter.write(OrderEvent.created(order, total));
        log.info("Order {} created restaurant={} customer={} items={}",
                order.getOrderId(), restaurantId, customerId, items.size());
        return toResponse(order);
    }

    /**
     * Restaurant staff move their own orders through the flow; admins can move any order;
     * a customer may only cancel their own order while it is still being prepared.
     */
    @Transactional
    public void updateOrderStatus(CurrentUser user, Long orderId, OrderStatus next) {
        Orders order = ordersRepository.findById(orderId)
                .filter(o -> user.canSeeOrder(o.getRestaurantId(), o.getCustomerId()))
                // 404 rather than 403: do not reveal that other people's orders exist
                .orElseThrow(() -> ResourceNotFoundException.order(orderId));

        OrderStatus previous = order.getStatus();
        if (user.isCustomer() && !(next == OrderStatus.CANCELLED && previous == OrderStatus.PREPARING)) {
            throw new AccessDeniedException("Customers can only cancel orders that are still being prepared");
        }
        if (!previous.canTransitionTo(next)) {
            throw new IllegalStatusTransitionException(previous, next);
        }

        order.setStatus(next);
        order.setUpdatedTime(clock.instant());
        // Flush now: the @Version check rejects a concurrent update of the same order here,
        // before the customer counter, the outbox event or the log line are written.
        ordersRepository.saveAndFlush(order);

        if (next == OrderStatus.DELIVERED) {
            customerRepository.incrementNumberOfOrder(order.getCustomerId());
        }
        outboxWriter.write(OrderEvent.statusChanged(order, previous));
        log.info("Order {} status {} -> {} by {}", orderId, previous, next, user.username());
    }

    private static CreateOrderResponse toResponse(Orders order) {
        return new CreateOrderResponse(order.getOrderId(), order.getStatus(), order.getTotalAmount());
    }

    private static OrderItem toOrderItem(Long orderId, Food food, int quantity) {
        OrderItem item = new OrderItem();
        item.setOrderId(orderId);
        item.setFoodId(food.getFoodId());
        item.setQuantity(quantity);
        item.setUnitPrice(food.getPrice());
        return item;
    }

    static String requestHash(Long restaurantId, Map<Long, Integer> sortedQuantities) {
        String canonical = restaurantId + "|" + sortedQuantities.entrySet().stream()
                .map(e -> e.getKey() + "x" + e.getValue())
                .collect(Collectors.joining(","));
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
