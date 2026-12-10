-- Fase 11: convites para o espaço (docs/database.md §3.10, RN-120 a RN-125).
-- Fora do RLS, como tenant_members: o aceite acontece sem espaço ativo (o convidado ainda não é
-- membro), e todo acesso passa pelo serviço, que confere o papel de quem convida e o e-mail de quem aceita.

CREATE TABLE tenant_invitations (
    id          uuid         PRIMARY KEY DEFAULT uuidv7(),
    tenant_id   uuid         NOT NULL REFERENCES tenants (id),
    email       varchar(255) NOT NULL,
    role        varchar(30)  NOT NULL,
    token_hash  char(64)     NOT NULL,
    status      varchar(30)  NOT NULL DEFAULT 'PENDING',
    invited_by  uuid         NOT NULL REFERENCES users (id),
    expires_at  timestamptz  NOT NULL,
    accepted_by uuid         REFERENCES users (id),
    accepted_at timestamptz,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT tenant_invitations_token_hash_key UNIQUE (token_hash),
    CONSTRAINT tenant_invitations_role_check     CHECK (role IN ('ADMIN', 'MEMBER')),
    CONSTRAINT tenant_invitations_status_check   CHECK (status IN ('PENDING', 'ACCEPTED', 'REVOKED')),
    CONSTRAINT tenant_invitations_email_check    CHECK (email = lower(btrim(email)) AND email <> ''),
    CONSTRAINT tenant_invitations_accepted_check
        CHECK ((status = 'ACCEPTED') = (accepted_by IS NOT NULL AND accepted_at IS NOT NULL))
);

-- No máximo um convite pendente por e-mail e espaço: convidar de novo renova o pendente (RN-120).
CREATE UNIQUE INDEX tenant_invitations_pending_key ON tenant_invitations (tenant_id, email) WHERE status = 'PENDING';
CREATE INDEX tenant_invitations_tenant_idx ON tenant_invitations (tenant_id, status);
