-- Fase 9 — Cartão avançado (docs/architecture.md §10.12, RN-110 a RN-116, docs/database.md §3.8).

-- Estorno (RN-110): movimentação REFUND ligada à compra, com a categoria dela.
ALTER TABLE transactions DROP CONSTRAINT transactions_type_check;
ALTER TABLE transactions ADD CONSTRAINT transactions_type_check
    CHECK (transaction_type IN ('INCOME', 'EXPENSE', 'TRANSFER', 'OPENING_BALANCE', 'REFUND'));

ALTER TABLE transactions ADD COLUMN refunded_transaction_id uuid;
ALTER TABLE transactions ADD CONSTRAINT transactions_refunded_fkey
    FOREIGN KEY (tenant_id, refunded_transaction_id) REFERENCES transactions (tenant_id, id);
ALTER TABLE transactions ADD CONSTRAINT transactions_refund_check
    CHECK ((transaction_type = 'REFUND') = (refunded_transaction_id IS NOT NULL));
ALTER TABLE transactions ADD CONSTRAINT transactions_refund_category_check
    CHECK (transaction_type <> 'REFUND' OR category_id IS NOT NULL);
CREATE INDEX transactions_refunded_idx ON transactions (tenant_id, refunded_transaction_id)
    WHERE refunded_transaction_id IS NOT NULL;

-- Tipos de item da fatura (RN-112, RN-114, RN-115): compra e encargo somam, estorno subtrai, e o par de saldo levado
-- (CARRYOVER) aponta para a outra fatura do par. O saldo levado por um estorno fica ligado a ele (deixa de contar se
-- o estorno for cancelado); o do rotativo não tem movimentação.
ALTER TABLE invoice_items ALTER COLUMN transaction_id DROP NOT NULL;
ALTER TABLE invoice_items ADD COLUMN item_kind varchar(20) NOT NULL DEFAULT 'PURCHASE';
ALTER TABLE invoice_items ADD COLUMN related_invoice_id uuid;
ALTER TABLE invoice_items ADD CONSTRAINT invoice_items_related_invoice_fkey
    FOREIGN KEY (tenant_id, related_invoice_id) REFERENCES invoices (tenant_id, id);
ALTER TABLE invoice_items ADD CONSTRAINT invoice_items_kind_check
    CHECK (item_kind IN ('PURCHASE', 'REFUND', 'CHARGE', 'CARRYOVER'));
ALTER TABLE invoice_items ADD CONSTRAINT invoice_items_carryover_check
    CHECK ((item_kind = 'CARRYOVER') = (related_invoice_id IS NOT NULL));
ALTER TABLE invoice_items ADD CONSTRAINT invoice_items_transaction_check
    CHECK (item_kind = 'CARRYOVER' OR transaction_id IS NOT NULL);
ALTER TABLE invoice_items ADD CONSTRAINT invoice_items_installment_kind_check
    CHECK (installment_id IS NULL OR item_kind = 'PURCHASE');
ALTER TABLE invoice_items DROP CONSTRAINT invoice_items_amount_check;
ALTER TABLE invoice_items ADD CONSTRAINT invoice_items_amount_check
    CHECK (CASE item_kind
               WHEN 'REFUND' THEN amount < 0
               WHEN 'CARRYOVER' THEN amount <> 0
               ELSE amount > 0
           END);

-- Um item só por compra à vista, por estorno e por encargo; o estorno pode ter vários pares de saldo levado.
DROP INDEX invoice_items_single_key;
CREATE UNIQUE INDEX invoice_items_single_key ON invoice_items (transaction_id)
    WHERE installment_id IS NULL AND item_kind <> 'CARRYOVER';
