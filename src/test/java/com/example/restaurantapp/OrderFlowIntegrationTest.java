package com.example.restaurantapp;

import com.example.restaurantapp.config.CacheConfig;
import com.example.restaurantapp.dataaccess.CustomerRepository;
import com.example.restaurantapp.dataaccess.OrdersRepository;
import com.example.restaurantapp.dataaccess.OutboxEventRepository;
import com.example.restaurantapp.enums.OrderStatus;
import com.example.restaurantapp.event.OutboxRelay;
import com.example.restaurantapp.exception.IllegalStatusTransitionException;
import com.example.restaurantapp.request.CreateOrderRequest;
import com.example.restaurantapp.security.CurrentUser;
import com.example.restaurantapp.security.Role;
import com.example.restaurantapp.service.order.CreateOrderResult;
import com.example.restaurantapp.service.order.OrderService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Runs against the real Flyway schema, dev seed data and JWT security on H2. */
@SpringBootTest
@AutoConfigureMockMvc
class OrderFlowIntegrationTest {

    private static final CurrentUser ROMA = new CurrentUser(3L, "roma", Role.RESTAURANT, null, 1L);
    private static final CurrentUser JANE = new CurrentUser(2L, "jane", Role.CUSTOMER, 2L, null);

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private OrderService orderService;
    @Autowired
    private OutboxRelay outboxRelay;
    @Autowired
    private OutboxEventRepository outboxEventRepository;
    @Autowired
    private OrdersRepository ordersRepository;
    @Autowired
    private CustomerRepository customerRepository;
    @Autowired
    private CacheManager cacheManager;

    // ---------------------------------------------------------------- menus

    @Test
    void menusArePublicScopedPerRestaurantAndCached() throws Exception {
        mockMvc.perform(get("/api/restaurants/1/menus/MONDAY"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.foods.length()").value(3))
                .andExpect(jsonPath("$.foods[*].name").value(not(hasItem("Old Lasagna"))));
        mockMvc.perform(get("/api/restaurants/2/menus/monday"))
                .andExpect(jsonPath("$.foods.length()").value(2));
        mockMvc.perform(get("/api/restaurants/1/menus/SUNDAY"))
                .andExpect(status().isNotFound());

        assertThat(cacheManager.getCache(CacheConfig.MENU_CACHE).get("1:MONDAY")).isNotNull();
        assertThat(cacheManager.getCache(CacheConfig.MENU_CACHE).get("1:SUNDAY")).isNull();
    }

    @Test
    void menuChangesAreVisibleImmediatelyDespiteTheCache() throws Exception {
        String roma = login("roma");
        // new dish, put on Saturday's menu
        String food = mockMvc.perform(authed(post("/api/restaurants/1/foods"), roma).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Panna Cotta\",\"type\":\"DESSERT\",\"price\":5.00}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long foodId = objectMapper.readTree(food).get("foodId").asLong();

        mockMvc.perform(authed(put("/api/restaurants/1/menus/saturday"), roma).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"foodIds\":[1," + foodId + "]}"))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/restaurants/1/menus/SATURDAY"))   // loads and caches
                .andExpect(jsonPath("$.foods.length()").value(2));

        // price change must not wait for the cache TTL
        mockMvc.perform(authed(patch("/api/restaurants/1/foods/" + foodId), roma).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"price\":5.50}"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/restaurants/1/menus/SATURDAY"))
                .andExpect(jsonPath("$.foods[?(@.name=='Panna Cotta')].price").value(hasItem(5.5)));

        // replacing the menu is visible right away too
        mockMvc.perform(authed(put("/api/restaurants/1/menus/SATURDAY"), roma).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"foodIds\":[" + foodId + "]}"))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/restaurants/1/menus/SATURDAY"))
                .andExpect(jsonPath("$.foods.length()").value(1));

        mockMvc.perform(authed(delete("/api/restaurants/1/menus/SATURDAY"), roma))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/restaurants/1/menus/SATURDAY"))
                .andExpect(status().isNotFound());
    }

    @Test
    void onlyTheRestaurantItselfOrAdminManagesItsMenu() throws Exception {
        String body = "{\"foodIds\":[1]}";
        mockMvc.perform(put("/api/restaurants/1/menus/SUNDAY").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(authed(put("/api/restaurants/1/menus/SUNDAY"), login("john")).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mockMvc.perform(authed(put("/api/restaurants/1/menus/SUNDAY"), login("grill")).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        // food 5 belongs to restaurant 2
        mockMvc.perform(authed(put("/api/restaurants/1/menus/SUNDAY"), login("roma")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"foodIds\":[5]}"))
                .andExpect(status().isUnprocessableEntity());
        mockMvc.perform(authed(put("/api/restaurants/1/menus/SUNDAY"), login("admin")).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isNoContent());
        mockMvc.perform(authed(delete("/api/restaurants/1/menus/SUNDAY"), login("admin")))
                .andExpect(status().isNoContent());
    }

    // ---------------------------------------------------------------- auth

    @Test
    void loginIssuesTokenAndRejectsBadCredentials() throws Exception {
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"john\",\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"nobody\",\"password\":\"password123\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/orders").header(HttpHeaders.AUTHORIZATION, "Bearer not.a.token"))
                .andExpect(status().isUnauthorized());
        assertThat(login("john")).isNotBlank();
    }

    // ---------------------------------------------------------------- orders

    @Test
    void fullOrderLifecycleWithOwnershipRules() throws Exception {
        String john = login("john");
        String roma = login("roma");
        int deliveredBefore = customerRepository.findById(1L).orElseThrow().getNumberOfOrder();

        long orderId = createOrder(john, "{\"restaurantId\":1,\"items\":[{\"foodId\":1,\"quantity\":2},{\"foodId\":2,\"quantity\":1}]}");

        mockMvc.perform(authed(get("/api/orders/{id}", orderId), john))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalAmount").value(27.0))
                .andExpect(jsonPath("$.customer.name").value("John"))
                .andExpect(jsonPath("$.priority").doesNotExist());
        mockMvc.perform(authed(get("/api/orders/{id}", orderId), roma))
                .andExpect(jsonPath("$.priority").value("LOW"))
                .andExpect(jsonPath("$.customerOrderCount").exists());
        // other customer / other restaurant cannot even see that the order exists
        mockMvc.perform(authed(get("/api/orders/{id}", orderId), login("jane"))).andExpect(status().isNotFound());
        mockMvc.perform(authed(get("/api/orders/{id}", orderId), login("grill"))).andExpect(status().isNotFound());

        // search is scoped to the caller whatever filters are passed
        mockMvc.perform(authed(get("/api/orders").param("status", "PREPARING").param("restaurantId", "2"), roma))
                .andExpect(jsonPath("$.content[*].restaurantId").value(everyItem(is(1))))
                .andExpect(jsonPath("$.content[*].orderId").value(hasItem((int) orderId)));
        mockMvc.perform(authed(get("/api/orders").param("customerId", "2"), john))
                .andExpect(jsonPath("$.content[*].customer.customerId").value(everyItem(is(1))));
        mockMvc.perform(authed(get("/api/orders"), login("admin")))
                .andExpect(status().isBadRequest()); // admin must scope the search

        // the customer cannot move the order forward, the restaurant can
        patchStatus(john, orderId, "DELIVERING").andExpect(status().isForbidden());
        patchStatus(roma, orderId, "DELIVERING").andExpect(status().isNoContent());
        patchStatus(john, orderId, "CANCELLED").andExpect(status().isForbidden()); // already on the way
        patchStatus(roma, orderId, "DELIVERED").andExpect(status().isNoContent());
        patchStatus(roma, orderId, "CANCELLED").andExpect(status().isConflict());

        assertThat(customerRepository.findById(1L).orElseThrow().getNumberOfOrder()).isEqualTo(deliveredBefore + 1);
    }

    @Test
    void customerCanCancelOwnOrderWhilePreparing() throws Exception {
        String jane = login("jane");
        long orderId = createOrder(jane, "{\"restaurantId\":2,\"items\":[{\"foodId\":6,\"quantity\":1}]}");
        patchStatus(jane, orderId, "CANCELLED").andExpect(status().isNoContent());
    }

    @Test
    void orderingUnavailableFoodIsRejected() throws Exception {
        String john = login("john");
        mockMvc.perform(authed(post("/api/orders"), john).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"restaurantId\":1,\"items\":[{\"foodId\":5,\"quantity\":1}]}"))
                .andExpect(status().isUnprocessableEntity()); // other restaurant's food
        mockMvc.perform(authed(post("/api/orders"), john).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"restaurantId\":1,\"items\":[{\"foodId\":4,\"quantity\":1}]}"))
                .andExpect(status().isUnprocessableEntity()); // inactive food
    }

    // ---------------------------------------------------------------- idempotency

    @Test
    void retriedOrderWithSameIdempotencyKeyIsCreatedOnce() throws Exception {
        String john = login("john");
        String key = "order-" + UUID.randomUUID();
        String body = "{\"restaurantId\":1,\"items\":[{\"foodId\":3,\"quantity\":1}]}";

        String first = postOrder(john, key, body).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String retry = postOrder(john, key, body).andExpect(status().isOk())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andReturn().getResponse().getContentAsString();
        assertThat(objectMapper.readTree(retry).get("orderId")).isEqualTo(objectMapper.readTree(first).get("orderId"));

        postOrder(john, key, "{\"restaurantId\":1,\"items\":[{\"foodId\":3,\"quantity\":2}]}")
                .andExpect(status().isUnprocessableEntity());
        // keys are per customer: jane may use the same key
        postOrder(login("jane"), key, body).andExpect(status().isCreated());
    }

    @Test
    void concurrentRetriesWithSameKeyCreateExactlyOneOrder() throws Exception {
        String key = "race-" + UUID.randomUUID();
        CreateOrderRequest request = new CreateOrderRequest(1L, List.of(new CreateOrderRequest.OrderLine(1L, 1)));

        List<CreateOrderResult> results = runConcurrently(6, () -> orderService.createOrder(JANE, request, key));

        assertThat(results).extracting(r -> r.response().orderId()).containsOnly(results.get(0).response().orderId());
        assertThat(results).filteredOn(r -> !r.replayed()).hasSize(1);
        assertThat(ordersRepository.findByCustomerIdAndIdempotencyKey(2L, key)).isPresent();
    }

    // ---------------------------------------------------------------- events & concurrency

    @Test
    void outboxEventsAreRelayed() throws Exception {
        String jane = login("jane");
        long orderId = createOrder(jane, "{\"restaurantId\":2,\"items\":[{\"foodId\":6,\"quantity\":1}]}");
        patchStatus(jane, orderId, "CANCELLED").andExpect(status().isNoContent());

        outboxRelay.relay();

        assertThat(outboxEventRepository.findAll())
                .filteredOn(e -> e.getAggregateId().equals(orderId))
                .hasSize(2)
                .allSatisfy(e -> {
                    assertThat(e.getPublishedAt()).isNotNull();
                    assertThat(e.getPartitionKey()).isEqualTo("2");
                });
    }

    @Test
    void concurrentStatusUpdatesCannotBothWin() throws Exception {
        String john = login("john");
        for (int round = 0; round < 5; round++) {
            long orderId = createOrder(john, "{\"restaurantId\":1,\"items\":[{\"foodId\":3,\"quantity\":1}]}");

            List<Object> outcomes = runConcurrently(2, () -> {
                try {
                    orderService.updateOrderStatus(ROMA, orderId, OrderStatus.DELIVERING);
                    return "ok";
                } catch (Exception e) {
                    return e;
                }
            });

            // Either the second thread saw DELIVERING (illegal transition) or both read
            // PREPARING and the version check rejected the slower commit.
            assertThat(outcomes).hasSize(2).containsOnlyOnce("ok");
            assertThat(outcomes).filteredOn(o -> !"ok".equals(o)).singleElement()
                    .isInstanceOfAny(IllegalStatusTransitionException.class, ObjectOptimisticLockingFailureException.class);
        }
    }

    // ---------------------------------------------------------------- helpers

    private String login(String username) throws Exception {
        String response = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"password123\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("accessToken").asText();
    }

    private static MockHttpServletRequestBuilder authed(MockHttpServletRequestBuilder request, String token) {
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    private ResultActions postOrder(String token, String idempotencyKey, String body) throws Exception {
        MockHttpServletRequestBuilder request = authed(post("/api/orders"), token)
                .contentType(MediaType.APPLICATION_JSON).content(body);
        if (idempotencyKey != null) {
            request.header("Idempotency-Key", idempotencyKey);
        }
        return mockMvc.perform(request);
    }

    private long createOrder(String token, String body) throws Exception {
        String response = postOrder(token, null, body).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("orderId").asLong();
    }

    private ResultActions patchStatus(String token, long orderId, String status) throws Exception {
        return mockMvc.perform(authed(patch("/api/orders/{id}/status", orderId), token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"" + status + "\"}"));
    }

    private static <T> List<T> runConcurrently(int threads, Supplier<T> task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<T>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                return task.get();
            }));
        }
        start.countDown();
        List<T> results = Collections.synchronizedList(new ArrayList<>());
        for (Future<T> future : futures) {
            results.add(future.get(10, TimeUnit.SECONDS));
        }
        pool.shutdown();
        return results;
    }
}
