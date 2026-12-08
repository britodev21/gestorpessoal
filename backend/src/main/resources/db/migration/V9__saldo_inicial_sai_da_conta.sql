-- O saldo inicial sai do cadastro da conta e vira movimentação (ajuste da fase 2, docs/architecture.md §10.3;
-- RN-03). Cada conta existente ganha um "Saldo inicial" com o valor e a data que tinha, inclusive os de valor
-- zero, para manter a data a partir da qual o saldo conta. O autor é o dono do espaço, e não há registro de
-- auditoria, porque é uma migração e não uma ação de alguém (docs/architecture.md §12, item 52).

DO $$
DECLARE
    tenant record;
BEGIN
    FOR tenant IN SELECT id FROM tenants LOOP
        -- O RLS forçado vale também para o dono das tabelas: o contexto do tenant libera só as linhas dele.
        PERFORM set_config('app.current_tenant', tenant.id::text, true);
        INSERT INTO transactions (tenant_id, transaction_type, financial_account_id, amount, transaction_date,
                                  description, created_by, created_at, updated_at)
        SELECT a.tenant_id, 'OPENING_BALANCE', a.id, a.initial_balance, a.initial_balance_date, 'Saldo inicial',
               (SELECT m.user_id
                  FROM tenant_members m
                 WHERE m.tenant_id = a.tenant_id AND m.role = 'OWNER'
                 ORDER BY m.created_at, m.user_id
                 LIMIT 1),
               a.created_at, a.created_at
          FROM financial_accounts a
         -- Filtro explícito: a migração continua certa mesmo se rodar com um papel que ignora o RLS.
         WHERE a.tenant_id = tenant.id;
    END LOOP;
    PERFORM set_config('app.current_tenant', '', true);
END
$$;

ALTER TABLE financial_accounts
    DROP COLUMN initial_balance,
    DROP COLUMN initial_balance_date;
