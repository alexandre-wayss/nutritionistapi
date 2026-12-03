-- Etapa 0: consultórios, usuários e vínculos.
-- Regras de isolamento: todo dado clínico futuro carrega clinic_id e referencia o pai pelo par (clinic_id, id),
-- para que o banco recuse relações acidentais entre consultórios.

CREATE TABLE clinic (
    id          uuid         PRIMARY KEY,
    name        varchar(200) NOT NULL,
    -- Fuso do consultório; usado futuramente pela agenda (RF-08).
    time_zone   varchar(64)  NOT NULL DEFAULT 'America/Sao_Paulo',
    created_at  timestamptz  NOT NULL DEFAULT now()
);

-- Usuário identificado pelo provedor OIDC: o par (issuer, subject) é a identidade externa.
-- Nenhuma senha é guardada aqui.
CREATE TABLE app_user (
    id            uuid         PRIMARY KEY,
    issuer        varchar(500) NOT NULL,
    subject       varchar(255) NOT NULL,
    display_name  varchar(200) NOT NULL,
    created_at    timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT uq_app_user_identity UNIQUE (issuer, subject)
);

CREATE TABLE clinic_membership (
    id          uuid        PRIMARY KEY,
    clinic_id   uuid        NOT NULL REFERENCES clinic (id),
    user_id     uuid        NOT NULL REFERENCES app_user (id),
    status      varchar(20) NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    version     bigint      NOT NULL DEFAULT 0,
    CONSTRAINT ck_membership_status CHECK (status IN ('ACTIVE', 'INACTIVE')),
    -- Também serve de alvo para chaves estrangeiras compostas (clinic_id, user_id):
    -- garante que um profissional referenciado pertence ao mesmo consultório do registro.
    CONSTRAINT uq_membership_clinic_user UNIQUE (clinic_id, user_id)
);

CREATE INDEX ix_membership_user ON clinic_membership (user_id);

CREATE TABLE membership_role (
    membership_id uuid        NOT NULL REFERENCES clinic_membership (id) ON DELETE CASCADE,
    role          varchar(30) NOT NULL,
    PRIMARY KEY (membership_id, role),
    CONSTRAINT ck_membership_role CHECK (role IN ('NUTRITIONIST', 'CLINIC_ADMIN', 'RECEPTIONIST'))
);
