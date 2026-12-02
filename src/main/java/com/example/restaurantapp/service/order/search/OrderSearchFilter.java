package com.example.restaurantapp.service.order.search;

import com.example.restaurantapp.dbmodel.Orders;
import com.example.restaurantapp.request.OrderSearchRequest;
import org.springframework.data.jpa.domain.Specification;

/**
 * One independent search criterion. Every applicable filter is AND-ed together,
 * so new combinations need no new class: adding a criterion means adding one filter.
 */
public interface OrderSearchFilter {

    boolean isApplicable(OrderSearchRequest request);

    Specification<Orders> toSpecification(OrderSearchRequest request);
}
