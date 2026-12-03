-- RF-07: trilha de auditoria. Guarda QUEM fez O QUÊ, em qual recurso, quando e com qual desfecho.
-- Nunca guarda conteúdo de prontuário nem credenciais.
CREATE TABLE audit_event (
    id             uuid         PRIMARY KEY,
    clinic_id      uuid         NOT NULL REFERENCES clinic (id),
    actor_user_id  uuid         REFERENCES app_user (id),
    action         varchar(60)  NOT NULL,
    resource_type  varchar(40)  NOT NULL,
    resource_id    uuid,
    outcome        varchar(20)  NOT NULL,
    occurred_at    timestamptz  NOT NULL,
    request_id     varchar(64),
    CONSTRAINT ck_audit_outcome CHECK (outcome IN ('SUCCESS', 'DENIED'))
);

CREATE INDEX ix_audit_clinic_time ON audit_event (clinic_id, occurred_at DESC, id DESC);
CREATE INDEX ix_audit_clinic_resource ON audit_event (clinic_id, resource_id);

-- A trilha é somente de inclusão: o usuário da aplicação não pode alterar nem apagar eventos.
-- (O bloco só age se o papel existir, como no Docker Compose; nos testes ele não existe.)
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'nutri_app') THEN
        REVOKE UPDATE, DELETE, TRUNCATE ON audit_event FROM nutri_app;
    END IF;
END
$$;
