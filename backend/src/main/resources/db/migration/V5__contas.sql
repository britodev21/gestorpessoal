-- Contas financeiras de cada tenant (com RLS). O saldo não é armazenado (RN-03).
-- Ver docs/database.md §3.3, §4 e §5.

CREATE TABLE financial_accounts (
    id                   uuid          PRIMARY KEY DEFAULT uuidv7(),
    tenant_id            uuid          NOT NULL REFERENCES tenants (id),
    name                 varchar(100)  NOT NULL,
    account_type         varchar(30)   NOT NULL,
    initial_balance      numeric(15,2) NOT NULL DEFAULT 0,
    initial_balance_date date          NOT NULL DEFAULT current_date,
    currency             char(3)       NOT NULL DEFAULT 'BRL',
    is_active            boolean       NOT NULL DEFAULT true,
    created_at           timestamptz   NOT NULL DEFAULT now(),
    updated_at           timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT financial_accounts_tenant_id_key UNIQUE (tenant_id, id),
    -- CREDIT_CARD entra na fase 5 (cartões)
    CONSTRAINT financial_accounts_type_check     CHECK (account_type IN ('BANK', 'WALLET', 'CASH')),
    CONSTRAINT financial_accounts_currency_check CHECK (currency = 'BRL')
);

CREATE UNIQUE INDEX financial_accounts_tenant_name_key ON financial_accounts (tenant_id, lower(name));

ALTER TABLE financial_accounts ENABLE ROW LEVEL SECURITY;
ALTER TABLE financial_accounts FORCE ROW LEVEL SECURITY;

CREATE POLICY tenant_isolation ON financial_accounts
    USING (tenant_id = app_current_tenant())
    WITH CHECK (tenant_id = app_current_tenant());

-- Exclusão permitida enquanto nada referencia a conta (RN-01); as FKs impedem o resto.
GRANT DELETE ON financial_accounts TO ${app_role};
