#!/bin/sh
set -eu
export PGCONNECT_TIMEOUT=5
for owner in USER SUBMISSION BATTLE RECOMMENDATION; do
 eval 'db=${'"${owner}"'_DB_NAME}; app=${'"${owner}"'_DB_USER}; apppass=${'"${owner}"'_DB_PASSWORD}; migrator=${'"${owner}"'_DB_MIGRATOR_USER}; migpass=${'"${owner}"'_DB_MIGRATOR_PASSWORD}'
 for identifier in "$db" "$app" "$migrator"; do
  case "$identifier" in ''|*[!a-z0-9_]*) echo 'Invalid database identifier' >&2; exit 1;; esac
 done
 # psql variables quoted as SQL literals/identifiers; never interpolate passwords into SQL.
 psql -X -q -v ON_ERROR_STOP=1 -d postgres -v db="$db" -v app="$app" -v apppass="$apppass" -v migrator="$migrator" -v migpass="$migpass" <<'SQL'
SELECT format('CREATE ROLE %I LOGIN PASSWORD %L', :'app', :'apppass') WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname=:'app') \gexec
SELECT format('CREATE ROLE %I LOGIN PASSWORD %L', :'migrator', :'migpass') WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname=:'migrator') \gexec
SELECT format('CREATE DATABASE %I OWNER %I', :'db', :'migrator') WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname=:'db') \gexec
REVOKE ALL ON DATABASE :"db" FROM PUBLIC;
GRANT CONNECT ON DATABASE :"db" TO :"app", :"migrator";
SQL
 psql -X -q -v ON_ERROR_STOP=1 -d "$db" -v app="$app" -v migrator="$migrator" <<'SQL'
REVOKE ALL ON SCHEMA public FROM PUBLIC;
CREATE SCHEMA IF NOT EXISTS app AUTHORIZATION :"migrator";
CREATE SCHEMA IF NOT EXISTS migration AUTHORIZATION :"migrator";
REVOKE ALL ON SCHEMA app, migration FROM PUBLIC;
REVOKE ALL ON SCHEMA migration FROM :"app";
GRANT USAGE ON SCHEMA app TO :"app";
ALTER DEFAULT PRIVILEGES FOR ROLE :"migrator" IN SCHEMA app GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO :"app";
ALTER DEFAULT PRIVILEGES FOR ROLE :"migrator" IN SCHEMA app GRANT USAGE, SELECT ON SEQUENCES TO :"app";
SQL
done
