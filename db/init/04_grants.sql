-- The read-only user may SELECT the four business tables and nothing else.
-- No grant on QUERY_AUDIT or QUERY_AUDIT_PKG: only the owner writes the audit trail.

ALTER SESSION SET CONTAINER = FREEPDB1;

GRANT SELECT ON askdata.customers   TO askdata_ro;
GRANT SELECT ON askdata.products    TO askdata_ro;
GRANT SELECT ON askdata.orders      TO askdata_ro;
GRANT SELECT ON askdata.order_items TO askdata_ro;
