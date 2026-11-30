package com.askdata.generator;

import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import com.askdata.exception.SqlGenerationException;

/**
 * Fixed answers for a few known questions, so the service can be tried and tested
 * without a model. The SQL is written in the SQLite style the real model produces
 * (LIMIT, AS before table aliases, double-quoted strings), so the Oracle dialect
 * adapter and the validator still do real work.
 */
public class StubSqlGenerator implements SqlGenerator {

    private static final Map<String, String> ANSWERS = new TreeMap<>(Map.of(
            "how many customers are there?",
            "SELECT count(*) FROM customers",

            "which customers are from india?",
            "SELECT name, city FROM customers WHERE country = \"India\"",

            "what are the 3 most expensive products?",
            "SELECT name, price FROM products ORDER BY price DESC LIMIT 3",

            "how many orders has each customer placed?",
            "SELECT T1.name, count(*) FROM customers AS T1 JOIN orders AS T2 "
                    + "ON T1.customer_id = T2.customer_id GROUP BY T1.name ORDER BY count(*) DESC",

            "what is the total revenue per product category?",
            "SELECT T1.category, sum(T2.quantity * T2.unit_price) FROM products AS T1 "
                    + "JOIN order_items AS T2 ON T1.product_id = T2.product_id GROUP BY T1.category",

            // Lets you see the safety check reject a query.
            "delete all customers",
            "DELETE FROM customers"));

    @Override
    public String generate(String question, String schemaDdl) {
        String sql = ANSWERS.get(question.strip().toLowerCase(Locale.ROOT));
        if (sql == null) {
            throw new SqlGenerationException(
                    "The stub generator only knows these questions: " + ANSWERS.keySet());
        }
        return sql;
    }

    @Override
    public String name() {
        return "stub";
    }
}
