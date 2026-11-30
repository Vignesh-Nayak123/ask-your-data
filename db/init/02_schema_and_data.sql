-- Small shop schema that the questions are asked against, plus seed data.
-- Column names avoid Oracle reserved words (DATE, SIZE, LEVEL...) on purpose,
-- because the model writes them unquoted.

ALTER SESSION SET CONTAINER = FREEPDB1;
ALTER SESSION SET CURRENT_SCHEMA = askdata;

CREATE TABLE customers (
  customer_id  NUMBER(10)     PRIMARY KEY,
  name         VARCHAR2(100)  NOT NULL,
  email        VARCHAR2(200)  NOT NULL,
  city         VARCHAR2(100),
  country      VARCHAR2(100),
  signup_date  DATE           NOT NULL
);

CREATE TABLE products (
  product_id  NUMBER(10)     PRIMARY KEY,
  name        VARCHAR2(100)  NOT NULL,
  category    VARCHAR2(50)   NOT NULL,
  price       NUMBER(10, 2)  NOT NULL
);

CREATE TABLE orders (
  order_id     NUMBER(10)    PRIMARY KEY,
  customer_id  NUMBER(10)    NOT NULL REFERENCES customers (customer_id),
  order_date   DATE          NOT NULL,
  status       VARCHAR2(20)  NOT NULL
);

CREATE TABLE order_items (
  order_item_id  NUMBER(10)     PRIMARY KEY,
  order_id       NUMBER(10)     NOT NULL REFERENCES orders (order_id),
  product_id     NUMBER(10)     NOT NULL REFERENCES products (product_id),
  quantity       NUMBER(5)      NOT NULL,
  unit_price     NUMBER(10, 2)  NOT NULL
);

INSERT INTO customers VALUES
  (1,  'Asha Rao',      'asha@example.com',   'Bengaluru', 'India',          DATE '2024-01-15'),
  (2,  'Rahul Mehta',   'rahul@example.com',  'Mumbai',    'India',          DATE '2024-02-03'),
  (3,  'Priya Nair',    'priya@example.com',  'Kochi',     'India',          DATE '2024-03-21'),
  (4,  'John Smith',    'john@example.com',   'London',    'United Kingdom', DATE '2024-04-10'),
  (5,  'Emma Brown',    'emma@example.com',   'Manchester','United Kingdom', DATE '2024-05-02'),
  (6,  'Lukas Weber',   'lukas@example.com',  'Berlin',    'Germany',        DATE '2024-06-18'),
  (7,  'Sofia Rossi',   'sofia@example.com',  'Milan',     'Italy',          DATE '2024-07-07'),
  (8,  'Carlos Diaz',   'carlos@example.com', 'Madrid',    'Spain',          DATE '2024-08-25'),
  (9,  'Mei Tanaka',    'mei@example.com',    'Tokyo',     'Japan',          DATE '2024-09-30'),
  (10, 'Olivia Wilson', 'olivia@example.com', 'New York',  'United States',  DATE '2024-11-12');

INSERT INTO products VALUES
  (1, 'Laptop Pro 14',        'Electronics', 1299.00),
  (2, 'Wireless Mouse',       'Electronics',   25.50),
  (3, 'Mechanical Keyboard',  'Electronics',   89.99),
  (4, 'Standing Desk',        'Furniture',    450.00),
  (5, 'Office Chair',         'Furniture',    249.00),
  (6, 'Notebook (pack of 5)', 'Stationery',    12.00),
  (7, 'Gel Pens (set of 10)', 'Stationery',     8.75),
  (8, 'Monitor 27 inch',      'Electronics',  329.00);

INSERT INTO orders VALUES
  (1,  1,  DATE '2025-01-05', 'DELIVERED'),
  (2,  1,  DATE '2025-02-14', 'DELIVERED'),
  (3,  2,  DATE '2025-02-20', 'DELIVERED'),
  (4,  3,  DATE '2025-03-01', 'CANCELLED'),
  (5,  4,  DATE '2025-03-15', 'DELIVERED'),
  (6,  5,  DATE '2025-04-02', 'SHIPPED'),
  (7,  6,  DATE '2025-04-18', 'DELIVERED'),
  (8,  7,  DATE '2025-05-09', 'DELIVERED'),
  (9,  8,  DATE '2025-05-30', 'PENDING'),
  (10, 9,  DATE '2025-06-11', 'DELIVERED'),
  (11, 10, DATE '2025-06-28', 'SHIPPED'),
  (12, 2,  DATE '2025-07-04', 'DELIVERED'),
  (13, 4,  DATE '2025-07-19', 'PENDING'),
  (14, 1,  DATE '2025-08-01', 'DELIVERED'),
  (15, 6,  DATE '2025-08-22', 'DELIVERED');

INSERT INTO order_items VALUES
  (1,  1,  1, 1, 1299.00),
  (2,  1,  2, 1,   25.50),
  (3,  2,  6, 3,   12.00),
  (4,  3,  3, 1,   89.99),
  (5,  3,  2, 2,   25.50),
  (6,  4,  4, 1,  450.00),
  (7,  5,  5, 2,  249.00),
  (8,  6,  8, 1,  329.00),
  (9,  7,  1, 1, 1299.00),
  (10, 7,  8, 2,  329.00),
  (11, 8,  7, 4,    8.75),
  (12, 9,  4, 1,  450.00),
  (13, 10, 3, 1,   89.99),
  (14, 10, 6, 2,   12.00),
  (15, 11, 5, 1,  249.00),
  (16, 12, 2, 3,   25.50),
  (17, 13, 1, 1, 1299.00),
  (18, 14, 8, 1,  329.00),
  (19, 15, 7, 2,    8.75),
  (20, 15, 3, 1,   89.99);

COMMIT;
