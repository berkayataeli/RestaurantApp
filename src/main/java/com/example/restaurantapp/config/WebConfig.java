package com.example.restaurantapp.config;

import com.example.restaurantapp.enums.OrderStatus;
import com.example.restaurantapp.security.CurrentUserArgumentResolver;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.format.FormatterRegistry;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.time.DayOfWeek;
import java.util.List;
import java.util.Locale;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    @Value("${app.cors.allowed-origins:*}")
    private String[] allowedOrigins;

    @Override
    public void addFormatters(FormatterRegistry registry) {
        // Path/query enums are accepted case-insensitively ("monday", "Monday", "MONDAY").
        registry.addConverter(String.class, DayOfWeek.class, caseInsensitive(DayOfWeek.class));
        registry.addConverter(String.class, OrderStatus.class, caseInsensitive(OrderStatus.class));
    }

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(new CurrentUserArgumentResolver());
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOrigins(allowedOrigins)
                .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE")
                .exposedHeaders("Location", "Idempotent-Replayed");
    }

    private static <E extends Enum<E>> Converter<String, E> caseInsensitive(Class<E> type) {
        return source -> Enum.valueOf(type, source.trim().toUpperCase(Locale.ROOT));
    }
}
