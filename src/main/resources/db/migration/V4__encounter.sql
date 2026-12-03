-- RF-03: atendimentos (prontuário). Um atendimento começa como rascunho, é finalizado e,
-- depois disso, só recebe adendos. O registro original nunca é alterado.
CREATE TABLE encounter (
    id                          uuid        PRIMARY KEY,
    clinic_id                   uuid        NOT NULL,
    patient_id                  uuid        NOT NULL,
    professional_user_id        uuid        NOT NULL,
    status                      varchar(20) NOT NULL,
    -- Data clínica: o dia do atendimento (data civil, sem horário).
    clinical_date               date        NOT NULL,
    anamnesis                   text,
    goals                       text,
    habits                      text,
    restrictions_and_allergies  text,
    observations                text,
    assessment                  text,
    conduct                     text,
    -- Datas de registro (instantes em UTC).
    created_at                  timestamptz NOT NULL,
    updated_at                  timestamptz NOT NULL,
    finalized_at                timestamptz,
    version                     bigint      NOT NULL,
    CONSTRAINT uq_encounter_clinic_id UNIQUE (clinic_id, id),
    CONSTRAINT uq_encounter_clinic_patient_id UNIQUE (clinic_id, patient_id, id),
    CONSTRAINT fk_encounter_patient FOREIGN KEY (clinic_id, patient_id) REFERENCES patient (clinic_id, id),
    CONSTRAINT fk_encounter_professional FOREIGN KEY (clinic_id, professional_user_id)
        REFERENCES clinic_membership (clinic_id, user_id),
    CONSTRAINT ck_encounter_status CHECK (status IN ('DRAFT', 'FINALIZED')),
    CONSTRAINT ck_encounter_finalized_at CHECK ((status = 'FINALIZED') = (finalized_at IS NOT NULL)),
    CONSTRAINT ck_encounter_text_size CHECK (
        coalesce(length(anamnesis), 0) <= 20000 AND coalesce(length(goals), 0) <= 20000
        AND coalesce(length(habits), 0) <= 20000 AND coalesce(length(restrictions_and_allergies), 0) <= 20000
        AND coalesce(length(observations), 0) <= 20000 AND coalesce(length(assessment), 0) <= 20000
        AND coalesce(length(conduct), 0) <= 20000)
);

CREATE INDEX ix_encounter_patient ON encounter (clinic_id, patient_id, clinical_date DESC, created_at DESC, id DESC);

-- Correção identificada e datada de um atendimento finalizado.
CREATE TABLE encounter_addendum (
    id              uuid        PRIMARY KEY,
    clinic_id       uuid        NOT NULL,
    encounter_id    uuid        NOT NULL,
    author_user_id  uuid        NOT NULL,
    text            text        NOT NULL,
    created_at      timestamptz NOT NULL,
    CONSTRAINT fk_addendum_encounter FOREIGN KEY (clinic_id, encounter_id) REFERENCES encounter (clinic_id, id),
    CONSTRAINT fk_addendum_author FOREIGN KEY (clinic_id, author_user_id)
        REFERENCES clinic_membership (clinic_id, user_id),
    CONSTRAINT ck_addendum_text CHECK (length(btrim(text)) > 0 AND length(text) <= 10000)
);

CREATE INDEX ix_addendum_encounter ON encounter_addendum (clinic_id, encounter_id, created_at, id);

-- Defesa no banco (além da regra na aplicação): atendimento finalizado e adendos são imutáveis.
CREATE FUNCTION forbid_finalized_encounter_change() RETURNS trigger AS $$
BEGIN
    IF OLD.status = 'FINALIZED' THEN
        RAISE EXCEPTION 'encounter % is finalized and cannot be changed', OLD.id;
    END IF;
    RETURN CASE WHEN TG_OP = 'DELETE' THEN OLD ELSE NEW END;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_encounter_immutable_when_finalized
    BEFORE UPDATE OR DELETE ON encounter
    FOR EACH ROW EXECUTE FUNCTION forbid_finalized_encounter_change();

CREATE FUNCTION forbid_change() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION '% rows are append-only', TG_TABLE_NAME;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_addendum_append_only
    BEFORE UPDATE OR DELETE ON encounter_addendum
    FOR EACH ROW EXECUTE FUNCTION forbid_change();
