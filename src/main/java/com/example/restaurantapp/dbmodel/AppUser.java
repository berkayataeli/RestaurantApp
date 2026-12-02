package com.example.restaurantapp.dbmodel;

import com.example.restaurantapp.security.Role;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "APP_USER")
@Getter
@Setter
@NoArgsConstructor
public class AppUser {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "USER_ID")
    private Long userId;

    @Column(name = "USERNAME", nullable = false, unique = true, length = 64)
    private String username;

    @Column(name = "PASSWORD_HASH", nullable = false, length = 100)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "ROLE", nullable = false, length = 16)
    private Role role;

    @Column(name = "CUSTOMER_ID")
    private Long customerId;

    @Column(name = "RESTAURANT_ID")
    private Long restaurantId;

    @Column(name = "ACTIVE", nullable = false)
    private boolean active = true;
}
