-- RF-04: medidas registradas em atendimentos e acompanhamento da evolução.
-- Linhas são imutáveis. Uma correção é uma NOVA linha que aponta para a anterior (corrects_id);
-- o valor vigente é o que ainda não foi corrigido. Medida ausente = não há linha (nunca zero).
CREATE TABLE measurement (
    id                 uuid          PRIMARY KEY,
    clinic_id          uuid          NOT NULL,
    patient_id         uuid          NOT NULL,
    encounter_id       uuid          NOT NULL,
    type               varchar(40)   NOT NULL,
    value              numeric(6, 2) NOT NULL,
    unit               varchar(10)   NOT NULL,
    measured_on        date          NOT NULL,
    recorded_by        uuid          NOT NULL,
    recorded_at        timestamptz   NOT NULL,
    corrects_id        uuid,
    correction_reason  varchar(500),
    CONSTRAINT uq_measurement_chain_key UNIQUE (clinic_id, patient_id, type, id),
    CONSTRAINT fk_measurement_encounter FOREIGN KEY (clinic_id, patient_id, encounter_id)
        REFERENCES encounter (clinic_id, patient_id, id),
    CONSTRAINT fk_measurement_recorded_by FOREIGN KEY (clinic_id, recorded_by)
        REFERENCES clinic_membership (clinic_id, user_id),
    -- A correção precisa ser do mesmo consultório, paciente e tipo da medida corrigida.
    CONSTRAINT fk_measurement_corrects FOREIGN KEY (clinic_id, patient_id, type, corrects_id)
        REFERENCES measurement (clinic_id, patient_id, type, id),
    CONSTRAINT ck_measurement_positive CHECK (value > 0),
    CONSTRAINT ck_measurement_type_unit CHECK (
        (type = 'WEIGHT' AND unit = 'kg')
        OR (type = 'BODY_FAT_PERCENTAGE' AND unit = '%')
        OR (type IN ('HEIGHT', 'WAIST_CIRCUMFERENCE', 'HIP_CIRCUMFERENCE', 'ABDOMINAL_CIRCUMFERENCE',
                     'ARM_CIRCUMFERENCE', 'CALF_CIRCUMFERENCE') AND unit = 'cm')),
    CONSTRAINT ck_measurement_correction_reason CHECK ((corrects_id IS NULL) = (correction_reason IS NULL))
);

-- Cada medida só pode ser corrigida uma vez (correções formam uma cadeia linear), mesmo sob concorrência.
CREATE UNIQUE INDEX uq_measurement_corrects ON measurement (corrects_id) WHERE corrects_id IS NOT NULL;
-- Um registro original por tipo em cada atendimento; mudanças posteriores são correções.
CREATE UNIQUE INDEX uq_measurement_original_per_encounter ON measurement (encounter_id, type) WHERE corrects_id IS NULL;
CREATE INDEX ix_measurement_series ON measurement (clinic_id, patient_id, type, measured_on);

CREATE TRIGGER trg_measurement_append_only
    BEFORE UPDATE OR DELETE ON measurement
    FOR EACH ROW EXECUTE FUNCTION forbid_change();
