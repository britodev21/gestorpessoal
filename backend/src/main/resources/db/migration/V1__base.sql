-- Base do banco: permissões padrão do papel da aplicação e função de contexto do tenant.
-- Ver docs/database.md §4.1 e §5.

GRANT USAGE ON SCHEMA public TO ${app_role};

-- Toda tabela criada pelo dono (Flyway) concede SELECT, INSERT e UPDATE ao papel da aplicação.
-- Exceções (DELETE permitido, somente leitura, somente inserção) são ajustadas na migração de cada tabela.
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT, INSERT, UPDATE ON TABLES TO ${app_role};

-- Tenant ativo da transação. Nulo quando não definido.
-- O NULLIF é necessário: depois que um set_config(..., true) termina, a variável volta
-- como string vazia (e não nula) naquela conexão, e ''::uuid geraria erro.
CREATE FUNCTION app_current_tenant() RETURNS uuid
LANGUAGE sql STABLE AS $$
  SELECT NULLIF(current_setting('app.current_tenant', true), '')::uuid
$$;
