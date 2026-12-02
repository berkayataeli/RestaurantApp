package com.example.restaurantapp.dataaccess;

import com.example.restaurantapp.dbmodel.OrderItem;
import com.example.restaurantapp.dto.OrderItemView;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface OrderItemRepository extends JpaRepository<OrderItem, Long> {

    @Query("""
            SELECT new com.example.restaurantapp.dto.OrderItemView(oi.orderId, f.foodId, f.name, oi.quantity, oi.unitPrice)
              FROM OrderItem oi JOIN Food f ON f.foodId = oi.foodId
             WHERE oi.orderId IN :orderIds
             ORDER BY oi.orderId, oi.orderItemId
            """)
    List<OrderItemView> findItemsByOrderIds(@Param("orderIds") Collection<Long> orderIds);
}
