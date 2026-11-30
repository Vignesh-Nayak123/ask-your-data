-- Audit trail for every /api/v1/ask request, written only through QUERY_AUDIT_PKG.
-- The read-only user gets no access to any of this.

ALTER SESSION SET CONTAINER = FREEPDB1;
ALTER SESSION SET CURRENT_SCHEMA = askdata;

CREATE TABLE query_audit (
  audit_id       NUMBER GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  created_at     TIMESTAMP DEFAULT SYSTIMESTAMP NOT NULL,
  question       VARCHAR2(1000) NOT NULL,
  generated_sql  VARCHAR2(4000),
  executed_sql   VARCHAR2(4000),
  status         VARCHAR2(30)   NOT NULL,
  row_count      NUMBER,
  latency_ms     NUMBER         NOT NULL,
  error_message  VARCHAR2(4000),
  CONSTRAINT query_audit_status_chk
    CHECK (status IN ('SUCCESS', 'REJECTED', 'GENERATION_FAILED', 'EXECUTION_FAILED'))
);

CREATE INDEX query_audit_created_idx ON query_audit (created_at);

CREATE OR REPLACE PACKAGE query_audit_pkg AS

  -- Records one request and returns the new audit_id.
  PROCEDURE log_request (
    p_question       IN  VARCHAR2,
    p_generated_sql  IN  VARCHAR2,
    p_executed_sql   IN  VARCHAR2,
    p_status         IN  VARCHAR2,
    p_row_count      IN  NUMBER,
    p_latency_ms     IN  NUMBER,
    p_error_message  IN  VARCHAR2,
    p_audit_id       OUT NUMBER
  );

  -- Totals over the whole audit table. success_rate is a percentage (0-100),
  -- avg_latency_ms is over successful requests only. Both are 0 when there is no data.
  PROCEDURE get_stats (
    p_total           OUT NUMBER,
    p_success         OUT NUMBER,
    p_rejected        OUT NUMBER,
    p_failed          OUT NUMBER,
    p_success_rate    OUT NUMBER,
    p_avg_latency_ms  OUT NUMBER
  );

END query_audit_pkg;
/

CREATE OR REPLACE PACKAGE BODY query_audit_pkg AS

  PROCEDURE log_request (
    p_question       IN  VARCHAR2,
    p_generated_sql  IN  VARCHAR2,
    p_executed_sql   IN  VARCHAR2,
    p_status         IN  VARCHAR2,
    p_row_count      IN  NUMBER,
    p_latency_ms     IN  NUMBER,
    p_error_message  IN  VARCHAR2,
    p_audit_id       OUT NUMBER
  ) IS
  BEGIN
    INSERT INTO query_audit (question, generated_sql, executed_sql, status,
                             row_count, latency_ms, error_message)
    VALUES (SUBSTR(p_question, 1, 1000),
            SUBSTR(p_generated_sql, 1, 4000),
            SUBSTR(p_executed_sql, 1, 4000),
            p_status,
            p_row_count,
            NVL(p_latency_ms, 0),
            SUBSTR(p_error_message, 1, 4000))
    RETURNING audit_id INTO p_audit_id;
    COMMIT;
  END log_request;

  PROCEDURE get_stats (
    p_total           OUT NUMBER,
    p_success         OUT NUMBER,
    p_rejected        OUT NUMBER,
    p_failed          OUT NUMBER,
    p_success_rate    OUT NUMBER,
    p_avg_latency_ms  OUT NUMBER
  ) IS
  BEGIN
    SELECT COUNT(*),
           COUNT(CASE WHEN status = 'SUCCESS'  THEN 1 END),
           COUNT(CASE WHEN status = 'REJECTED' THEN 1 END),
           COUNT(CASE WHEN status IN ('GENERATION_FAILED', 'EXECUTION_FAILED') THEN 1 END),
           NVL(ROUND(AVG(CASE WHEN status = 'SUCCESS' THEN latency_ms END)), 0)
      INTO p_total, p_success, p_rejected, p_failed, p_avg_latency_ms
      FROM query_audit;

    IF p_total = 0 THEN
      p_success_rate := 0;
    ELSE
      p_success_rate := ROUND(p_success * 100 / p_total, 1);
    END IF;
  END get_stats;

END query_audit_pkg;
/
