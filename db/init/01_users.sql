-- Runs once, on the first start of the Oracle container, as SYS.
-- Creates two database users:
--   ASKDATA     owns the business tables, the audit table and the PL/SQL package.
--   ASKDATA_RO  can only SELECT the business tables. Generated SQL runs as this user,
--               so even a query that slipped past the Java validator cannot change data.
-- The passwords are local development values. Change them for anything real.

ALTER SESSION SET CONTAINER = FREEPDB1;

CREATE USER askdata IDENTIFIED BY askdata_pw
  DEFAULT TABLESPACE users
  QUOTA UNLIMITED ON users;
GRANT CREATE SESSION, CREATE TABLE, CREATE PROCEDURE, CREATE SEQUENCE TO askdata;

CREATE USER askdata_ro IDENTIFIED BY askdata_ro_pw;
GRANT CREATE SESSION TO askdata_ro;
