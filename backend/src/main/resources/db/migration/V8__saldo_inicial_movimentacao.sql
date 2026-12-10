-- Saldo inicial como movimentação (ajuste da fase 2, docs/architecture.md §10.3; RN-03, RN-04).
-- O tipo OPENING_BALANCE diz quanto a conta tinha no início de um dia: pode ser zero ou negativo, não tem
-- categoria, destino nem meio de pagamento, e cada conta tem no máximo um não cancelado.

ALTER TABLE transactions DROP CONSTRAINT transactions_type_check;
ALTER TABLE transactions ADD CONSTRAINT transactions_type_check
    CHECK (transaction_type IN ('INCOME', 'EXPENSE', 'TRANSFER', 'OPENING_BALANCE'));

ALTER TABLE transactions DROP CONSTRAINT transactions_amount_check;
ALTER TABLE transactions ADD CONSTRAINT transactions_amount_check
    CHECK (amount > 0 OR transaction_type = 'OPENING_BALANCE');

-- O destino já é exigido só na transferência (transactions_destination_check).
ALTER TABLE transactions ADD CONSTRAINT transactions_opening_balance_shape_check
    CHECK (transaction_type <> 'OPENING_BALANCE' OR (category_id IS NULL AND payment_method IS NULL));

CREATE UNIQUE INDEX transactions_opening_balance_key ON transactions (tenant_id, financial_account_id)
    WHERE transaction_type = 'OPENING_BALANCE' AND status = 'POSTED';
