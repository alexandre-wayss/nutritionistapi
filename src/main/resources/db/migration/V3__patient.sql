-- RF-02: cadastro de pacientes. Dados mínimos (RNF-04): nome, nascimento e contatos opcionais.
CREATE TABLE patient (
    id                   uuid         PRIMARY KEY,
    clinic_id            uuid         NOT NULL REFERENCES clinic (id),
    -- Profissional responsável. A FK composta garante que ele tem vínculo com o MESMO consultório.
    responsible_user_id  uuid         NOT NULL,
    full_name            varchar(200) NOT NULL,
    -- Nome normalizado (minúsculo, sem acentos) usado na busca. Mantido pela aplicação.
    search_name          varchar(200) NOT NULL,
    birth_date           date,
    email                varchar(254),
    phone                varchar(30),
    status               varchar(20)  NOT NULL,
    archived_at          timestamptz,
    created_at           timestamptz  NOT NULL,
    updated_at           timestamptz  NOT NULL,
    version              bigint       NOT NULL,
    CONSTRAINT uq_patient_clinic_id UNIQUE (clinic_id, id),
    CONSTRAINT fk_patient_responsible FOREIGN KEY (clinic_id, responsible_user_id)
        REFERENCES clinic_membership (clinic_id, user_id),
    CONSTRAINT ck_patient_status CHECK (status IN ('ACTIVE', 'ARCHIVED')),
    CONSTRAINT ck_patient_archived_at CHECK ((status = 'ARCHIVED') = (archived_at IS NOT NULL)),
    CONSTRAINT ck_patient_name_not_blank CHECK (length(btrim(full_name)) > 0)
);

CREATE INDEX ix_patient_list ON patient (clinic_id, responsible_user_id, status, search_name, id);
