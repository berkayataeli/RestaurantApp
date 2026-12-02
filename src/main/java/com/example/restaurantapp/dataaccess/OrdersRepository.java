package com.example.restaurantapp.dataaccess;

import com.example.restaurantapp.dbmodel.Orders;
import com.example.restaurantapp.dto.OrderHeaderView;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface OrdersRepository extends JpaRepository<Orders, Long>, JpaSpecificationExecutor<Orders> {

    @Query("""
            SELECT new com.example.restaurantapp.dto.OrderHeaderView(
                       o.orderId, o.restaurantId, o.status, o.createdTime, o.updatedTime,
                       c.customerId, c.name, c.surname, c.phoneNumber, c.address, c.numberOfOrder)
              FROM Orders o JOIN Customer c ON c.customerId = o.customerId
             WHERE o.orderId = :orderId
            """)
    Optional<OrderHeaderView> findHeader(@Param("orderId") Long orderId);

    Optional<Orders> findByCustomerIdAndIdempotencyKey(Long customerId, String idempotencyKey);
}
