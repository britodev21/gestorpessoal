-- Cria os papéis e os bancos do Gestor Pessoal (desenvolvimento e testes).
-- Idempotente: pode ser executado mais de uma vez.
--
-- Uso (como superusuário):
--   psql -h localhost -U postgres -d postgres -f infrastructure/db/init-roles.sql
-- Senhas próprias:
--   psql ... -v owner_password='...' -v app_password='...' -f infrastructure/db/init-roles.sql
--
-- gestor_owner: dono do schema, usado apenas pelo Flyway.
-- gestor_app:   usado pela aplicação; não é superusuário e não ignora RLS.
-- Ver docs/architecture.md §6.3.

\set ON_ERROR_STOP on

\if :{?owner_password}
\else
  \set owner_password 'gestor_owner_dev'
\endif

\if :{?app_password}
\else
  \set app_password 'gestor_app_dev'
\endif

SELECT format('CREATE ROLE gestor_owner LOGIN PASSWORD %L', :'owner_password')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'gestor_owner')
\gexec

SELECT format('CREATE ROLE gestor_app LOGIN NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE PASSWORD %L', :'app_password')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'gestor_app')
\gexec

ALTER ROLE gestor_app NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE;

SELECT 'CREATE DATABASE gestorpessoal OWNER gestor_owner ENCODING ''UTF8'' TEMPLATE template0'
WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = 'gestorpessoal')
\gexec

SELECT 'CREATE DATABASE gestorpessoal_test OWNER gestor_owner ENCODING ''UTF8'' TEMPLATE template0'
WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = 'gestorpessoal_test')
\gexec

REVOKE ALL ON DATABASE gestorpessoal FROM PUBLIC;
REVOKE ALL ON DATABASE gestorpessoal_test FROM PUBLIC;
GRANT CONNECT ON DATABASE gestorpessoal TO gestor_app;
GRANT CONNECT ON DATABASE gestorpessoal_test TO gestor_app;
