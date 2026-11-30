package com.askdata.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;

import com.askdata.api.dto.AskResponse;
import com.askdata.config.AskDataProperties;
import com.askdata.exception.QueryExecutionException;
import com.askdata.exception.SqlGenerationException;
import com.askdata.exception.UnsafeSqlException;
import com.askdata.generator.StubSqlGenerator;
import com.askdata.repository.AuditRepository;
import com.askdata.repository.AuditRepository.AuditRecord;
import com.askdata.repository.QueryRepository;
import com.askdata.repository.QueryRepository.QueryResult;
import com.askdata.schema.SchemaProvider;
import com.askdata.schema.SchemaProvider.Schema;
import com.askdata.sql.OracleDialectAdapter;
import com.askdata.sql.SqlValidator;

/**
 * The /ask flow with the stub generator and the real adapter and validator.
 * Only the database-facing classes are mocked.
 */
@ExtendWith(MockitoExtension.class)
class AskServiceTest {

    private static final List<String> TABLES = List.of("customers", "products", "orders", "order_items");

    @Mock
    private SchemaProvider schemaProvider;
    @Mock
    private QueryRepository queryRepository;
    @Mock
    private AuditRepository auditRepository;

    private AskService service;

    @BeforeEach
    void setUp() {
        AskDataProperties props = new AskDataProperties("stub", TABLES, 100, 10, 20, null, null);
        service = new AskService(schemaProvider, new StubSqlGenerator(), new OracleDialectAdapter(),
                new SqlValidator(props), queryRepository, auditRepository, props);
        when(schemaProvider.getSchema()).thenReturn(new Schema("CREATE TABLE \"customers\" (...);",
                Set.of("customers", "products", "orders", "order_items", "name", "city", "country", "price")));
    }

    @Test
    void successRewritesSqlForOracleRunsItAndAudits() {
        when(queryRepository.run(anyString())).thenReturn(new QueryResult(List.of("name", "city"),
                List.of(Map.of("name", "Asha Rao", "city", "Bengaluru"))));
        when(auditRepository.log(any())).thenReturn(42L);

        AskResponse response = service.ask("Which customers are from India?");

        String expectedSql = "SELECT name, city FROM customers WHERE country = 'India'";
        verify(queryRepository).run(expectedSql);
        assertThat(response.generatedSql()).isEqualTo("SELECT name, city FROM customers WHERE country = \"India\"");
        assertThat(response.executedSql()).isEqualTo(expectedSql);
        assertThat(response.status()).isEqualTo("SUCCESS");
        assertThat(response.rowCount()).isEqualTo(1);
        assertThat(response.auditId()).isEqualTo(42L);
        assertThat(response.generator()).isEqualTo("stub");

        AuditRecord audit = capturedAudit();
        assertThat(audit.status()).isEqualTo("SUCCESS");
        assertThat(audit.executedSql()).isEqualTo(expectedSql);
        assertThat(audit.rowCount()).isEqualTo(1);
    }

    @Test
    void limitIsRewrittenBeforeExecution() {
        when(queryRepository.run(anyString())).thenReturn(new QueryResult(List.of("name"), List.of()));

        service.ask("What are the 3 most expensive products?");

        verify(queryRepository).run("SELECT name, price FROM products ORDER BY price DESC FETCH FIRST 3 ROWS ONLY");
    }

    @Test
    void unsafeSqlIsRejectedNeverRunAndAuditedAsRejected() {
        assertThatThrownBy(() -> service.ask("delete all customers"))
                .isInstanceOf(UnsafeSqlException.class);

        verify(queryRepository, never()).run(anyString());
        AuditRecord audit = capturedAudit();
        assertThat(audit.status()).isEqualTo("REJECTED");
        assertThat(audit.generatedSql()).isEqualTo("DELETE FROM customers");
        assertThat(audit.executedSql()).isNull();
    }

    @Test
    void unknownQuestionIsAuditedAsGenerationFailed() {
        assertThatThrownBy(() -> service.ask("What is the meaning of life?"))
                .isInstanceOf(SqlGenerationException.class);

        AuditRecord audit = capturedAudit();
        assertThat(audit.status()).isEqualTo("GENERATION_FAILED");
        assertThat(audit.generatedSql()).isNull();
    }

    @Test
    void oracleErrorIsAuditedAsExecutionFailedWithTheSql() {
        when(queryRepository.run(anyString())).thenThrow(
                new QueryExecutionException("ORA-00942: table or view does not exist", "SELECT ...", null));

        assertThatThrownBy(() -> service.ask("How many customers are there?"))
                .isInstanceOf(QueryExecutionException.class);

        AuditRecord audit = capturedAudit();
        assertThat(audit.status()).isEqualTo("EXECUTION_FAILED");
        assertThat(audit.executedSql()).isEqualTo("SELECT count(*) FROM customers");
        assertThat(audit.errorMessage()).contains("ORA-00942");
    }

    @Test
    void auditFailureDoesNotHideTheAnswer() {
        when(queryRepository.run(anyString())).thenReturn(new QueryResult(List.of("count(*)"),
                List.of(Map.of("count(*)", 10))));
        when(auditRepository.log(any())).thenThrow(new DataAccessResourceFailureException("db down"));

        AskResponse response = service.ask("How many customers are there?");

        assertThat(response.status()).isEqualTo("SUCCESS");
        assertThat(response.auditId()).isNull();
    }

    private AuditRecord capturedAudit() {
        ArgumentCaptor<AuditRecord> captor = ArgumentCaptor.forClass(AuditRecord.class);
        verify(auditRepository).log(captor.capture());
        return captor.getValue();
    }
}
