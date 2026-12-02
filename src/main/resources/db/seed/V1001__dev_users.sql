-- Local development login accounts. Every password is: password123
INSERT INTO app_user (username, password_hash, role, customer_id, restaurant_id, active)
VALUES ('john', '$2a$10$rKjY7hE6RDRhIpBs4eL89.V3RsJUiLtunO6/lgubdAH0v.ROsxXNu', 'CUSTOMER', 1, NULL, TRUE);
INSERT INTO app_user (username, password_hash, role, customer_id, restaurant_id, active)
VALUES ('jane', '$2a$10$rKjY7hE6RDRhIpBs4eL89.V3RsJUiLtunO6/lgubdAH0v.ROsxXNu', 'CUSTOMER', 2, NULL, TRUE);
INSERT INTO app_user (username, password_hash, role, customer_id, restaurant_id, active)
VALUES ('roma', '$2a$10$rKjY7hE6RDRhIpBs4eL89.V3RsJUiLtunO6/lgubdAH0v.ROsxXNu', 'RESTAURANT', NULL, 1, TRUE);
INSERT INTO app_user (username, password_hash, role, customer_id, restaurant_id, active)
VALUES ('grill', '$2a$10$rKjY7hE6RDRhIpBs4eL89.V3RsJUiLtunO6/lgubdAH0v.ROsxXNu', 'RESTAURANT', NULL, 2, TRUE);
INSERT INTO app_user (username, password_hash, role, customer_id, restaurant_id, active)
VALUES ('admin', '$2a$10$rKjY7hE6RDRhIpBs4eL89.V3RsJUiLtunO6/lgubdAH0v.ROsxXNu', 'ADMIN', NULL, NULL, TRUE);
