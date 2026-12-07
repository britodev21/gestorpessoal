-- Auditoria das operações financeiras (RN-70). Somente inserção para a aplicação.
-- Ver docs/database.md §3.7 e §4.

CREATE TABLE audit_logs (
    id          uuid        PRIMARY KEY DEFAULT uuidv7(),
    tenant_id   uuid        NOT NULL REFERENCES tenants (id),
    user_id     uuid        REFERENCES users (id),
    action      varchar(50) NOT NULL,
    entity_type varchar(50) NOT NULL,
    entity_id   uuid,
    changes     jsonb,
    created_at  timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX audit_logs_entity_idx  ON audit_logs (tenant_id, entity_type, entity_id);
CREATE INDEX audit_logs_created_idx ON audit_logs (tenant_id, created_at DESC);

ALTER TABLE audit_logs ENABLE ROW LEVEL SECURITY;
ALTER TABLE audit_logs FORCE ROW LEVEL SECURITY;

CREATE POLICY tenant_isolation ON audit_logs
    USING (tenant_id = app_current_tenant())
    WITH CHECK (tenant_id = app_current_tenant());

REVOKE UPDATE ON audit_logs FROM ${app_role};
