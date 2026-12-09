#!/bin/sh
# Roda uma vez, quando o volume do banco é criado: papéis e banco do Gestor Pessoal (docs/architecture.md §6.3).
# gestor_owner é dono do schema e só o Flyway usa; gestor_app é o da aplicação, sem superusuário e sem ignorar RLS.
set -eu

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname postgres \
  -v owner_password="$DB_OWNER_PASSWORD" -v app_password="$DB_APP_PASSWORD" <<'SQL'
SELECT format('CREATE ROLE gestor_owner LOGIN PASSWORD %L', :'owner_password') \gexec
SELECT format('CREATE ROLE gestor_app LOGIN NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE PASSWORD %L',
              :'app_password') \gexec
CREATE DATABASE gestorpessoal OWNER gestor_owner ENCODING 'UTF8' TEMPLATE template0;
REVOKE ALL ON DATABASE gestorpessoal FROM PUBLIC;
GRANT CONNECT ON DATABASE gestorpessoal TO gestor_app;
SQL
