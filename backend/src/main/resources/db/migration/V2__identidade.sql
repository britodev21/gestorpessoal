-- Identidade e multitenancy. Tabelas sem RLS: acessadas apenas pelos módulos auth, user e tenant.
-- Ver docs/database.md §3.1.

CREATE TABLE users (
    id            uuid         PRIMARY KEY DEFAULT uuidv7(),
    name          varchar(100) NOT NULL,
    email         varchar(254) NOT NULL,
    password_hash varchar(255) NOT NULL,
    status        varchar(30)  NOT NULL DEFAULT 'ACTIVE',
    last_login_at timestamptz,
    created_at    timestamptz  NOT NULL DEFAULT now(),
    updated_at    timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT users_email_key       UNIQUE (email),
    CONSTRAINT users_email_lowercase CHECK (email = lower(email)),
    CONSTRAINT users_status_check    CHECK (status IN ('ACTIVE', 'BLOCKED'))
);

CREATE TABLE tenants (
    id         uuid         PRIMARY KEY DEFAULT uuidv7(),
    name       varchar(100) NOT NULL,
    status     varchar(30)  NOT NULL DEFAULT 'ACTIVE',
    timezone   varchar(50)  NOT NULL DEFAULT 'America/Sao_Paulo',
    created_at timestamptz  NOT NULL DEFAULT now(),
    updated_at timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT tenants_status_check CHECK (status IN ('ACTIVE', 'SUSPENDED', 'CLOSED'))
);

CREATE TABLE tenant_members (
    id         uuid        PRIMARY KEY DEFAULT uuidv7(),
    tenant_id  uuid        NOT NULL REFERENCES tenants (id),
    user_id    uuid        NOT NULL REFERENCES users (id),
    role       varchar(30) NOT NULL,
    status     varchar(30) NOT NULL DEFAULT 'ACTIVE',
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT tenant_members_tenant_user_key UNIQUE (tenant_id, user_id),
    CONSTRAINT tenant_members_role_check      CHECK (role IN ('OWNER', 'ADMIN', 'MEMBER')),
    CONSTRAINT tenant_members_status_check    CHECK (status IN ('ACTIVE', 'REMOVED'))
);

CREATE INDEX tenant_members_user_idx ON tenant_members (user_id);

CREATE TABLE refresh_tokens (
    id             uuid         PRIMARY KEY DEFAULT uuidv7(),
    user_id        uuid         NOT NULL REFERENCES users (id),
    token_hash     char(64)     NOT NULL,
    family_id      uuid         NOT NULL,
    expires_at     timestamptz  NOT NULL,
    revoked_at     timestamptz,
    replaced_by_id uuid         REFERENCES refresh_tokens (id),
    user_agent     varchar(255),
    created_at     timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT refresh_tokens_token_hash_key UNIQUE (token_hash)
);

CREATE INDEX refresh_tokens_user_idx   ON refresh_tokens (user_id);
CREATE INDEX refresh_tokens_family_idx ON refresh_tokens (family_id);

CREATE TABLE password_reset_tokens (
    id         uuid        PRIMARY KEY DEFAULT uuidv7(),
    user_id    uuid        NOT NULL REFERENCES users (id),
    token_hash char(64)    NOT NULL,
    expires_at timestamptz NOT NULL,
    used_at    timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT password_reset_tokens_token_hash_key UNIQUE (token_hash)
);

-- Limpeza de tokens expirados (database.md §5).
GRANT DELETE ON refresh_tokens, password_reset_tokens TO ${app_role};
