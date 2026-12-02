package com.example.restaurantapp.dbmodel;

import com.example.restaurantapp.enums.OrderStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "ORDERS")
@Getter
@Setter
@NoArgsConstructor
public class Orders {

    // Pooled sequence: the id is known right after persist (no read-back query)
    // and inserts can be JDBC-batched, which IDENTITY prevents.
    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "orders_seq")
    @SequenceGenerator(name = "orders_seq", sequenceName = "orders_seq", allocationSize = 50)
    @Column(name = "ORDER_ID")
    private Long orderId;

    @Column(name = "RESTAURANT_ID", nullable = false)
    private Long restaurantId;

    @Column(name = "CUSTOMER_ID", nullable = false)
    private Long customerId;

    @Column(name = "STATUS", nullable = false)
    private OrderStatus status;

    @Column(name = "CREATED_TIME", nullable = false)
    private Instant createdTime;

    @Column(name = "UPDATED_TIME")
    private Instant updatedTime;

    @Column(name = "TOTAL_AMOUNT", nullable = false, precision = 10, scale = 2)
    private BigDecimal totalAmount;

    /** Client-supplied Idempotency-Key, unique per customer. */
    @Column(name = "IDEMPOTENCY_KEY", length = 64)
    private String idempotencyKey;

    /** Fingerprint of the original request, to reject a reused key with a different body. */
    @Column(name = "REQUEST_HASH", length = 64)
    private String requestHash;

    // Optimistic locking: concurrent status updates can no longer silently overwrite each other.
    @Version
    @Column(name = "VERSION", nullable = false)
    private long version;
}
