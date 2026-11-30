package com.askdata.schema;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.askdata.schema.SchemaProvider.Column;
import com.askdata.schema.SchemaProvider.ForeignKey;
import com.askdata.schema.SchemaProvider.Table;

/** The rendering half of SchemaProvider; reading the data dictionary is covered by the smoke test. */
class SchemaProviderTest {

    private static final List<Table> TABLES = List.of(
            new Table("customers",
                    List.of(new Column("customer_id", "INTEGER"), new Column("name", "TEXT")),
                    List.of("customer_id"), List.of()),
            new Table("orders",
                    List.of(new Column("order_id", "INTEGER"), new Column("customer_id", "INTEGER"),
                            new Column("order_date", "DATETIME")),
                    List.of("order_id"),
                    List.of(new ForeignKey("customer_id", "customers", "customer_id"))));

    @Test
    void rendersSpiderStyleDdl() {
        String expected = """
                CREATE TABLE "customers" (
                "customer_id" INTEGER,
                "name" TEXT,
                PRIMARY KEY ("customer_id")
                );

                CREATE TABLE "orders" (
                "order_id" INTEGER,
                "customer_id" INTEGER,
                "order_date" DATETIME,
                PRIMARY KEY ("order_id"),
                FOREIGN KEY ("customer_id") REFERENCES "customers"("customer_id")
                );""";
        assertThat(SchemaProvider.render(TABLES)).isEqualTo(expected);
    }

    @Test
    void collectsTableAndColumnNames() {
        assertThat(SchemaProvider.identifiers(TABLES))
                .containsExactlyInAnyOrder("customers", "orders", "customer_id", "name", "order_id", "order_date");
    }

    @Test
    void mapsOracleTypesToSpiderTypes() {
        assertThat(SchemaProvider.toSpiderType("NUMBER", 0)).isEqualTo("INTEGER");
        assertThat(SchemaProvider.toSpiderType("NUMBER", 2)).isEqualTo("REAL");
        assertThat(SchemaProvider.toSpiderType("VARCHAR2", 0)).isEqualTo("TEXT");
        assertThat(SchemaProvider.toSpiderType("CLOB", 0)).isEqualTo("TEXT");
        assertThat(SchemaProvider.toSpiderType("DATE", 0)).isEqualTo("DATETIME");
        assertThat(SchemaProvider.toSpiderType("TIMESTAMP(6)", 6)).isEqualTo("DATETIME");
    }
}
