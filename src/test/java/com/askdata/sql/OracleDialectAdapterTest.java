package com.askdata.sql;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;

import org.junit.jupiter.api.Test;

class OracleDialectAdapterTest {

    private static final Set<String> KNOWN = Set.of(
            "customers", "orders", "products", "order_items",
            "customer_id", "name", "country", "price", "order_date", "status");

    private final OracleDialectAdapter adapter = new OracleDialectAdapter();

    @Test
    void removesTrailingSemicolons() {
        assertThat(adapter.adapt("SELECT name FROM customers;", KNOWN))
                .isEqualTo("SELECT name FROM customers");
        assertThat(adapter.adapt("SELECT name FROM customers ; ;  ", KNOWN))
                .isEqualTo("SELECT name FROM customers");
    }

    @Test
    void rewritesLimitToFetchFirst() {
        assertThat(adapter.adapt("SELECT name FROM products ORDER BY price DESC LIMIT 3", KNOWN))
                .isEqualTo("SELECT name FROM products ORDER BY price DESC FETCH FIRST 3 ROWS ONLY");
        assertThat(adapter.adapt("select name from products limit 1", KNOWN))
                .isEqualTo("select name from products FETCH FIRST 1 ROWS ONLY");
    }

    @Test
    void rewritesLimitWithOffset() {
        assertThat(adapter.adapt("SELECT name FROM products LIMIT 5 OFFSET 10", KNOWN))
                .isEqualTo("SELECT name FROM products OFFSET 10 ROWS FETCH NEXT 5 ROWS ONLY");
        assertThat(adapter.adapt("SELECT name FROM products LIMIT 10, 5", KNOWN))
                .isEqualTo("SELECT name FROM products OFFSET 10 ROWS FETCH NEXT 5 ROWS ONLY");
    }

    @Test
    void dropsAsBeforeTableAliases() {
        String spider = "SELECT T1.name FROM customers AS T1 JOIN orders AS T2 ON T1.customer_id = T2.customer_id";
        assertThat(adapter.adapt(spider, KNOWN))
                .isEqualTo("SELECT T1.name FROM customers T1 JOIN orders T2 ON T1.customer_id = T2.customer_id");
    }

    @Test
    void keepsAsForColumnAliases() {
        assertThat(adapter.adapt("SELECT count(*) AS total FROM customers", KNOWN))
                .isEqualTo("SELECT count(*) AS total FROM customers");
    }

    @Test
    void turnsDoubleQuotedValuesIntoStringLiterals() {
        assertThat(adapter.adapt("SELECT name FROM customers WHERE country = \"India\"", KNOWN))
                .isEqualTo("SELECT name FROM customers WHERE country = 'India'");
        assertThat(adapter.adapt("SELECT name FROM customers WHERE name = \"O'Brien\"", KNOWN))
                .isEqualTo("SELECT name FROM customers WHERE name = 'O''Brien'");
    }

    @Test
    void turnsDoubleQuotedSchemaNamesIntoPlainIdentifiers() {
        assertThat(adapter.adapt("SELECT \"name\" FROM \"Customers\"", KNOWN))
                .isEqualTo("SELECT name FROM customers");
    }

    @Test
    void rewritesIfnullToNvl() {
        assertThat(adapter.adapt("SELECT IFNULL(status, 'none') FROM orders", KNOWN))
                .isEqualTo("SELECT NVL(status, 'none') FROM orders");
    }

    @Test
    void neverChangesTextInsideStringLiterals() {
        String sql = "SELECT name FROM products WHERE name = 'limit 5 AS x; IFNULL(' LIMIT 2";
        assertThat(adapter.adapt(sql, KNOWN))
                .isEqualTo("SELECT name FROM products WHERE name = 'limit 5 AS x; IFNULL(' FETCH FIRST 2 ROWS ONLY");
    }

    @Test
    void leavesOracleSqlUnchanged() {
        String oracle = "SELECT c.name FROM customers c WHERE c.country = 'India' FETCH FIRST 5 ROWS ONLY";
        assertThat(adapter.adapt(oracle, KNOWN)).isEqualTo(oracle);
    }
}
