-- Fase 12: notificações, preferências e limites de gasto (docs/database.md §3.11, RN-130 a RN-137).

CREATE TABLE notifications (
    id                uuid          PRIMARY KEY DEFAULT uuidv7(),
    tenant_id         uuid          NOT NULL REFERENCES tenants (id),
    user_id           uuid          NOT NULL REFERENCES users (id),
    notification_type varchar(50)   NOT NULL,
    title             varchar(150)  NOT NULL,
    body              varchar(1000),
    link              varchar(255),
    dedupe_key        varchar(150)  NOT NULL,
    read_at           timestamptz,
    emailed_at        timestamptz,
    created_at        timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT notifications_type_check CHECK (notification_type IN
        ('DUE_SOON', 'DUE_TODAY', 'OVERDUE', 'INVOICE_DUE', 'INVOICE_SUMMARY', 'SPENDING_LIMIT')),
    -- Um aviso por chave, pessoa e espaço: o job pode rodar de novo sem repetir (RN-135).
    CONSTRAINT notifications_dedupe_key UNIQUE (tenant_id, user_id, dedupe_key)
);

CREATE INDEX notifications_user_idx ON notifications (tenant_id, user_id, created_at DESC);

ALTER TABLE notifications ENABLE ROW LEVEL SECURITY;
ALTER TABLE notifications FORCE ROW LEVEL SECURITY;

CREATE POLICY tenant_isolation ON notifications
    USING (tenant_id = app_current_tenant())
    WITH CHECK (tenant_id = app_current_tenant());

-- A limpeza dos lidos com mais de 90 dias (RN-137).
GRANT DELETE ON notifications TO ${app_role};

CREATE TABLE notification_preferences (
    id                          uuid        PRIMARY KEY DEFAULT uuidv7(),
    tenant_id                   uuid        NOT NULL REFERENCES tenants (id),
    user_id                     uuid        NOT NULL REFERENCES users (id),
    due_enabled                 boolean     NOT NULL DEFAULT true,
    due_days_before             integer     NOT NULL DEFAULT 3,
    invoice_summary_enabled     boolean     NOT NULL DEFAULT true,
    invoice_summary_every_days  integer     NOT NULL DEFAULT 3,
    spending_enabled            boolean     NOT NULL DEFAULT true,
    email_enabled               boolean     NOT NULL DEFAULT false,
    created_at                  timestamptz NOT NULL DEFAULT now(),
    updated_at                  timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT notification_preferences_user_key UNIQUE (tenant_id, user_id),
    CONSTRAINT notification_preferences_days_check  CHECK (due_days_before BETWEEN 0 AND 15),
    CONSTRAINT notification_preferences_every_check CHECK (invoice_summary_every_days BETWEEN 1 AND 30)
);

ALTER TABLE notification_preferences ENABLE ROW LEVEL SECURITY;
ALTER TABLE notification_preferences FORCE ROW LEVEL SECURITY;

CREATE POLICY tenant_isolation ON notification_preferences
    USING (tenant_id = app_current_tenant())
    WITH CHECK (tenant_id = app_current_tenant());

CREATE TABLE spending_limits (
    id          uuid          PRIMARY KEY DEFAULT uuidv7(),
    tenant_id   uuid          NOT NULL REFERENCES tenants (id),
    category_id uuid,
    amount      numeric(15,2) NOT NULL,
    created_at  timestamptz   NOT NULL DEFAULT now(),
    updated_at  timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT spending_limits_amount_check CHECK (amount > 0),
    -- Um limite para o total do mês (categoria nula) e no máximo um por categoria (RN-134).
    CONSTRAINT spending_limits_category_key UNIQUE NULLS NOT DISTINCT (tenant_id, category_id),
    CONSTRAINT spending_limits_category_fk
        FOREIGN KEY (tenant_id, category_id) REFERENCES categories (tenant_id, id) ON DELETE CASCADE
);

ALTER TABLE spending_limits ENABLE ROW LEVEL SECURITY;
ALTER TABLE spending_limits FORCE ROW LEVEL SECURITY;

CREATE POLICY tenant_isolation ON spending_limits
    USING (tenant_id = app_current_tenant())
    WITH CHECK (tenant_id = app_current_tenant());

GRANT DELETE ON spending_limits TO ${app_role};
