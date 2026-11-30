package com.askdata.sql;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.askdata.exception.UnsafeSqlException;

class SqlValidatorTest {

    private final SqlValidator validator =
            new SqlValidator(Set.of("customers", "products", "orders", "order_items"));

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT count(*) FROM customers",
            "select name, email from customers where country = 'India'",
            "SELECT name FROM customers;",
            "SELECT c.name, o.order_date FROM customers c JOIN orders o ON c.customer_id = o.customer_id",
            "SELECT p.name FROM products p INNER JOIN order_items oi ON p.product_id = oi.product_id",
            "SELECT * FROM customers c, orders o WHERE c.customer_id = o.customer_id",
            "SELECT name FROM products WHERE price > (SELECT AVG(price) FROM products)",
            "SELECT * FROM (SELECT name, price FROM products) WHERE price > 100",
            "WITH big AS (SELECT * FROM orders WHERE status = 'DELIVERED') SELECT count(*) FROM big",
            "SELECT EXTRACT(YEAR FROM order_date) AS yr, count(*) FROM orders GROUP BY EXTRACT(YEAR FROM order_date)",
            "SELECT name FROM customers WHERE name = 'drop table; delete from x -- not code'",
            "SELECT name FROM customers WHERE name = 'O''Brien'",
            "SELECT name FROM products ORDER BY price DESC FETCH FIRST 3 ROWS ONLY"
    })
    void acceptsReadOnlyQueriesOnAllowedTables(String sql) {
        assertThatCode(() -> validator.validate(sql)).doesNotThrowAnyException();
    }

    @Test
    void rejectsEmptySql() {
        assertRejected("   ", "empty");
        assertRejected(null, "empty");
    }

    @Test
    void rejectsMultipleStatements() {
        assertRejected("SELECT * FROM customers; DELETE FROM customers", "single SQL statement");
        assertRejected("SELECT * FROM customers;;", "single SQL statement");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "DELETE FROM customers",
            "UPDATE customers SET name = 'x'",
            "INSERT INTO customers VALUES (1)",
            "DROP TABLE customers",
            "TRUNCATE TABLE orders",
            "BEGIN NULL; END;",
            "CALL something()"
    })
    void rejectsStatementsThatAreNotSelect(String sql) {
        assertThatThrownBy(() -> validator.validate(sql)).isInstanceOf(UnsafeSqlException.class);
    }

    @Test
    void rejectsForbiddenKeywordsInsideASelect() {
        assertRejected("SELECT * FROM customers FOR UPDATE", "UPDATE");
        assertRejected("SELECT name INTO x FROM customers", "INTO");
        assertRejected("WITH x AS (SELECT 1 FROM customers) DELETE FROM customers", "DELETE");
    }

    @Test
    void rejectsPackageCalls() {
        assertRejected("SELECT DBMS_RANDOM.VALUE FROM customers", "DBMS_RANDOM");
        assertRejected("SELECT UTL_HTTP.REQUEST('http://x') FROM customers", "UTL_HTTP");
    }

    @Test
    void rejectsComments() {
        assertRejected("SELECT * FROM customers -- comment", "comments");
        assertRejected("SELECT * /* hi */ FROM customers", "comments");
    }

    @Test
    void rejectsTablesOutsideTheAllowList() {
        assertRejected("SELECT * FROM query_audit", "query_audit");
        assertRejected("SELECT * FROM customers c JOIN all_users u ON 1 = 1", "all_users");
        assertRejected("SELECT * FROM customers, dual", "dual");
        assertRejected("SELECT * FROM customers WHERE customer_id IN (SELECT user_id FROM all_users)", "all_users");
    }

    @Test
    void rejectsSchemaQualifiedTables() {
        assertRejected("SELECT * FROM sys.user$", "Schema-qualified");
        assertRejected("SELECT * FROM askdata.customers", "Schema-qualified");
    }

    @Test
    void rejectsUnterminatedLiteral() {
        assertRejected("SELECT * FROM customers WHERE name = 'abc", "Unterminated");
    }

    private void assertRejected(String sql, String messagePart) {
        assertThatThrownBy(() -> validator.validate(sql))
                .isInstanceOf(UnsafeSqlException.class)
                .hasMessageContaining(messagePart);
    }
}
