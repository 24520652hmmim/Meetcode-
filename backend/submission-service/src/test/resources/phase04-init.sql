-- Disposable integration-only roles. No credential here is a working local/production secret.
CREATE ROLE it_migrator LOGIN PASSWORD 'synthetic-migrator-only';
CREATE ROLE it_runtime LOGIN PASSWORD 'synthetic-runtime-only';
REVOKE ALL ON DATABASE meetcode_submission_it FROM PUBLIC;
GRANT CONNECT ON DATABASE meetcode_submission_it TO it_migrator,it_runtime;
REVOKE ALL ON SCHEMA public FROM PUBLIC;
CREATE SCHEMA app AUTHORIZATION it_migrator;
CREATE SCHEMA migration AUTHORIZATION it_migrator;
GRANT USAGE ON SCHEMA app TO it_runtime;
ALTER DEFAULT PRIVILEGES FOR ROLE it_migrator IN SCHEMA app GRANT SELECT,INSERT,UPDATE,DELETE ON TABLES TO it_runtime;
ALTER DEFAULT PRIVILEGES FOR ROLE it_migrator IN SCHEMA app GRANT USAGE,SELECT ON SEQUENCES TO it_runtime;
