package com.example.restaurantapp.dataaccess;

import com.example.restaurantapp.dbmodel.Customer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CustomerRepository extends JpaRepository<Customer, Long> {

    /** Atomic in-database increment: no read-modify-write race under concurrency. */
    @Modifying
    @Query("UPDATE Customer c SET c.numberOfOrder = c.numberOfOrder + 1 WHERE c.customerId = :customerId")
    int incrementNumberOfOrder(@Param("customerId") Long customerId);
}
