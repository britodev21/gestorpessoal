-- Fase 13: planos e assinatura (docs/database.md §3.12, RN-140 a RN-147).
-- Sem linha, o espaço está no Pro em teste até TRIAL_DAYS dias depois de criado; depois, no Grátis (RN-140).

CREATE TABLE subscriptions (
    id                       uuid         PRIMARY KEY DEFAULT uuidv7(),
    tenant_id                uuid         NOT NULL REFERENCES tenants (id),
    plan                     varchar(20)  NOT NULL,
    status                   varchar(20)  NOT NULL,
    provider                 varchar(30),
    provider_subscription_id varchar(100),
    trial_ends_at            timestamptz,
    current_period_end       date,
    canceled_at              timestamptz,
    created_at               timestamptz  NOT NULL DEFAULT now(),
    updated_at               timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT subscriptions_tenant_key      UNIQUE (tenant_id),
    CONSTRAINT subscriptions_provider_id_key UNIQUE (provider_subscription_id),
    CONSTRAINT subscriptions_plan_check      CHECK (plan IN ('FREE', 'PRO')),
    CONSTRAINT subscriptions_status_check    CHECK (status IN ('PENDING', 'ACTIVE', 'PAST_DUE', 'CANCELED')),
    CONSTRAINT subscriptions_provider_check  CHECK (provider IN ('COURTESY', 'MERCADO_PAGO')),
    CONSTRAINT subscriptions_provider_id_check
        CHECK ((provider = 'MERCADO_PAGO') = (provider_subscription_id IS NOT NULL))
);

-- Os espaços que já existiam ganham o Pro como cortesia, sem fim (RN-141). Antes de ligar o RLS, que
-- exigiria o espaço no contexto para cada linha.
INSERT INTO subscriptions (tenant_id, plan, status, provider)
SELECT id, 'PRO', 'ACTIVE', 'COURTESY' FROM tenants;

ALTER TABLE subscriptions ENABLE ROW LEVEL SECURITY;
ALTER TABLE subscriptions FORCE ROW LEVEL SECURITY;

CREATE POLICY tenant_isolation ON subscriptions
    USING (tenant_id = app_current_tenant())
    WITH CHECK (tenant_id = app_current_tenant());
