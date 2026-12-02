package com.example.restaurantapp.service.order;

import com.example.restaurantapp.dataaccess.CustomerRepository;
import com.example.restaurantapp.dataaccess.OrderItemRepository;
import com.example.restaurantapp.dataaccess.OrdersRepository;
import com.example.restaurantapp.dbmodel.Customer;
import com.example.restaurantapp.dbmodel.Orders;
import com.example.restaurantapp.dto.OrderHeaderView;
import com.example.restaurantapp.dto.OrderItemView;
import com.example.restaurantapp.enums.OrderStatus;
import com.example.restaurantapp.exception.ResourceNotFoundException;
import com.example.restaurantapp.security.CurrentUser;
import com.example.restaurantapp.request.OrderSearchRequest;
import com.example.restaurantapp.response.CustomerInfo;
import com.example.restaurantapp.response.OrderDetailResponse;
import com.example.restaurantapp.response.OrderItemResponse;
import com.example.restaurantapp.response.OrderSummaryResponse;
import com.example.restaurantapp.response.PageResponse;
import com.example.restaurantapp.service.order.search.OrderSearchFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Read side of orders. Every response is built with a fixed number of queries,
 * independent of page size (no N+1).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OrderQueryService {

    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdTime"), Sort.Order.desc("orderId"));

    private final OrdersRepository ordersRepository;
    private final OrderItemRepository orderItemRepository;
    private final CustomerRepository customerRepository;
    private final OrderPriorityCalculator priorityCalculator;
    private final List<OrderSearchFilter> searchFilters;

    /**
     * 2 queries: order + customer join, then items. Restaurant staff and admins get the
     * restaurant view (customer's order count, kitchen priority); customers get the plain view.
     */
    public OrderDetailResponse getDetail(CurrentUser user, Long orderId) {
        OrderHeaderView header = ordersRepository.findHeader(orderId)
                .filter(h -> user.canSeeOrder(h.restaurantId(), h.customerId()))
                // 404 rather than 403: do not reveal that other people's orders exist
                .orElseThrow(() -> ResourceNotFoundException.order(orderId));
        List<OrderItemResponse> items = orderItemRepository.findItemsByOrderIds(List.of(orderId)).stream()
                .map(OrderItemResponse::from)
                .toList();

        boolean restaurantView = !user.isCustomer();
        return new OrderDetailResponse(
                header.orderId(),
                header.restaurantId(),
                header.status(),
                header.createdTime(),
                header.updatedTime(),
                new CustomerInfo(header.customerId(), header.customerName(), header.customerSurname(),
                        header.phoneNumber(), header.address()),
                items,
                OrderItemResponse.total(items),
                restaurantView ? header.customerOrderCount() : null,
                restaurantView && header.status() == OrderStatus.PREPARING
                        ? priorityCalculator.priorityOf(header.createdTime()) : null);
    }

    /** At most 4 queries per page: orders, count, customers, items. */
    public PageResponse<OrderSummaryResponse> search(CurrentUser user, OrderSearchRequest requested) {
        OrderSearchRequest request = scopeToUser(user, requested);
        Specification<Orders> spec = searchFilters.stream()
                .filter(filter -> filter.isApplicable(request))
                .map(filter -> filter.toSpecification(request))
                .reduce(Specification::and)
                .orElseThrow();

        Page<Orders> page = ordersRepository.findAll(spec,
                PageRequest.of(request.pageOrDefault(), request.sizeOrDefault(), NEWEST_FIRST));
        if (page.isEmpty()) {
            return PageResponse.of(page, List.of());
        }

        List<Orders> orders = page.getContent();
        List<Long> orderIds = orders.stream().map(Orders::getOrderId).toList();
        List<Long> customerIds = orders.stream().map(Orders::getCustomerId).distinct().toList();

        Map<Long, Customer> customers = customerRepository.findAllById(customerIds).stream()
                .collect(Collectors.toMap(Customer::getCustomerId, Function.identity()));
        Map<Long, List<OrderItemResponse>> itemsByOrder = orderItemRepository.findItemsByOrderIds(orderIds).stream()
                .collect(Collectors.groupingBy(OrderItemView::orderId,
                        Collectors.mapping(OrderItemResponse::from, Collectors.toList())));

        List<OrderSummaryResponse> content = orders.stream()
                .map(order -> toSummary(order, customers.get(order.getCustomerId()),
                        itemsByOrder.getOrDefault(order.getOrderId(), List.of())))
                .toList();
        return PageResponse.of(page, content);
    }

    /** Customers only ever see their own orders and restaurants their own, whatever they ask for. */
    private static OrderSearchRequest scopeToUser(CurrentUser user, OrderSearchRequest request) {
        OrderSearchRequest scoped = switch (user.role()) {
            case CUSTOMER -> request.withCustomerId(user.customerId());
            case RESTAURANT -> request.withRestaurantId(user.restaurantId());
            case ADMIN -> request;
        };
        if (!scoped.isScoped()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "restaurantId or customerId is required");
        }
        return scoped;
    }

    private static OrderSummaryResponse toSummary(Orders order, Customer customer, List<OrderItemResponse> items) {
        CustomerInfo customerInfo = customer == null ? null : new CustomerInfo(customer.getCustomerId(),
                customer.getName(), customer.getSurname(), customer.getPhoneNumber(), customer.getAddress());
        return new OrderSummaryResponse(order.getOrderId(), order.getRestaurantId(), order.getStatus(),
                order.getCreatedTime(), order.getUpdatedTime(), customerInfo, items, OrderItemResponse.total(items));
    }
}
