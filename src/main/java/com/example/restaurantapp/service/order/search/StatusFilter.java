package com.example.restaurantapp.service.order.search;

import com.example.restaurantapp.dbmodel.Orders;
import com.example.restaurantapp.request.OrderSearchRequest;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;

@Component
public class StatusFilter implements OrderSearchFilter {

    @Override
    public boolean isApplicable(OrderSearchRequest request) {
        return request.status() != null;
    }

    @Override
    public Specification<Orders> toSpecification(OrderSearchRequest request) {
        return (root, query, cb) -> cb.equal(root.get("status"), request.status());
    }
}
