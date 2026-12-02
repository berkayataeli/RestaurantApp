package com.example.restaurantapp.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;

@Configuration
@EnableScheduling
public class AppConfig {

    /** Injected instead of calling System.currentTimeMillis(), so time-based logic is testable. */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
