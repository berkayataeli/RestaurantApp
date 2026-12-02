-- Local development seed data. Only loaded by the default (H2) profile,
-- never by the prod profile (see spring.flyway.locations).

INSERT INTO restaurant (name, active) VALUES ('Trattoria Roma', TRUE);
INSERT INTO restaurant (name, active) VALUES ('Anatolian Grill', TRUE);

INSERT INTO customer (name, surname, email, phone_number, address, number_of_order)
VALUES ('John', 'Doe', 'john@example.com', '5550000001', '1 Main Street', 0);
INSERT INTO customer (name, surname, email, phone_number, address, number_of_order)
VALUES ('Jane', 'Roe', 'jane@example.com', '5550000002', '2 Main Street', 0);

INSERT INTO food (restaurant_id, name, type, description, price, active) VALUES (1, 'Arancini', 'STARTER', 'Fried rice balls', 7.50, TRUE);
INSERT INTO food (restaurant_id, name, type, description, price, active) VALUES (1, 'Margherita', 'MAIN', 'Tomato, mozzarella, basil', 12.00, TRUE);
INSERT INTO food (restaurant_id, name, type, description, price, active) VALUES (1, 'Tiramisu', 'DESSERT', 'Coffee dessert', 6.00, TRUE);
INSERT INTO food (restaurant_id, name, type, description, price, active) VALUES (1, 'Old Lasagna', 'MAIN', 'Retired dish', 11.00, FALSE);
INSERT INTO food (restaurant_id, name, type, description, price, active) VALUES (2, 'Mercimek Corbasi', 'STARTER', 'Lentil soup', 4.00, TRUE);
INSERT INTO food (restaurant_id, name, type, description, price, active) VALUES (2, 'Adana Kebap', 'MAIN', 'Spicy minced kebab', 15.00, TRUE);

INSERT INTO menu (restaurant_id, day_of_week) VALUES (1, 'MONDAY');
INSERT INTO menu (restaurant_id, day_of_week) VALUES (1, 'TUESDAY');
INSERT INTO menu (restaurant_id, day_of_week) VALUES (1, 'WEDNESDAY');
INSERT INTO menu (restaurant_id, day_of_week) VALUES (1, 'THURSDAY');
INSERT INTO menu (restaurant_id, day_of_week) VALUES (1, 'FRIDAY');
INSERT INTO menu (restaurant_id, day_of_week) VALUES (2, 'MONDAY');

INSERT INTO menu_item (menu_id, food_id)
SELECT m.menu_id, f.food_id FROM menu m JOIN food f ON f.restaurant_id = m.restaurant_id;
