-- RF-08: agenda do consultório, horário de funcionamento configurável e consultas com bloqueio de sobreposição.
-- btree_gist permite combinar igualdade (clinic_id, professional_user_id) com interseção de intervalos (tstzrange)
-- em uma exclusion constraint do PostgreSQL, impedindo duas consultas ativas sobrepostas mesmo sob concorrência.
CREATE EXTENSION IF NOT EXISTS btree_gist;

ALTER TABLE clinic
    ADD COLUMN updated_at timestamptz NOT NULL DEFAULT now(),
    ADD COLUMN row_version bigint NOT NULL DEFAULT 0;

UPDATE clinic SET updated_at = created_at;

CREATE TABLE clinic_working_window (
    id           uuid        PRIMARY KEY,
    clinic_id    uuid        NOT NULL REFERENCES clinic (id) ON DELETE CASCADE,
    day_of_week  varchar(12) NOT NULL,
    start_time   time        NOT NULL,
    end_time     time        NOT NULL,
    CONSTRAINT uq_working_window_start UNIQUE (clinic_id, day_of_week, start_time),
    CONSTRAINT ck_working_window_day CHECK (day_of_week IN (
        'MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY')),
    CONSTRAINT ck_working_window_order CHECK (start_time < end_time)
);

CREATE INDEX ix_working_window_clinic_day ON clinic_working_window (clinic_id, day_of_week, start_time);

CREATE TABLE appointment (
    id                    uuid          PRIMARY KEY,
    clinic_id             uuid          NOT NULL,
    patient_id            uuid          NOT NULL,
    professional_user_id  uuid          NOT NULL,
    starts_at             timestamptz   NOT NULL,
    ends_at               timestamptz   NOT NULL,
    status                varchar(20)   NOT NULL,
    notes                 varchar(2000),
    cancellation_reason   varchar(500),
    created_by            uuid          NOT NULL,
    created_at            timestamptz   NOT NULL,
    updated_at            timestamptz   NOT NULL,
    confirmed_at          timestamptz,
    canceled_at           timestamptz,
    attended_at           timestamptz,
    no_show_at            timestamptz,
    row_version           bigint        NOT NULL DEFAULT 0,
    CONSTRAINT uq_appointment_clinic_id UNIQUE (clinic_id, id),
    CONSTRAINT fk_appointment_patient FOREIGN KEY (clinic_id, patient_id)
        REFERENCES patient (clinic_id, id),
    CONSTRAINT fk_appointment_professional FOREIGN KEY (clinic_id, professional_user_id)
        REFERENCES clinic_membership (clinic_id, user_id),
    CONSTRAINT fk_appointment_created_by FOREIGN KEY (clinic_id, created_by)
        REFERENCES clinic_membership (clinic_id, user_id),
    CONSTRAINT ck_appointment_interval CHECK (
        ends_at > starts_at
        AND ends_at - starts_at >= interval '5 minutes'
        AND ends_at - starts_at <= interval '8 hours'),
    CONSTRAINT ck_appointment_status CHECK (
        status IN ('SCHEDULED', 'CONFIRMED', 'CANCELED', 'ATTENDED', 'NO_SHOW')),
    CONSTRAINT ck_appointment_state_timestamps CHECK (
        (status = 'SCHEDULED' AND confirmed_at IS NULL AND canceled_at IS NULL
            AND attended_at IS NULL AND no_show_at IS NULL AND cancellation_reason IS NULL)
        OR (status = 'CONFIRMED' AND confirmed_at IS NOT NULL AND canceled_at IS NULL
            AND attended_at IS NULL AND no_show_at IS NULL AND cancellation_reason IS NULL)
        OR (status = 'CANCELED' AND canceled_at IS NOT NULL
            AND attended_at IS NULL AND no_show_at IS NULL)
        OR (status = 'ATTENDED' AND attended_at IS NOT NULL
            AND canceled_at IS NULL AND no_show_at IS NULL AND cancellation_reason IS NULL)
        OR (status = 'NO_SHOW' AND no_show_at IS NOT NULL
            AND canceled_at IS NULL AND attended_at IS NULL AND cancellation_reason IS NULL)),
    -- Regra central do RF-08: duas consultas ativas (não canceladas) do mesmo profissional não podem se sobrepor.
    -- Intervalo semiaberto '[)' permite consultas encostadas (ex.: 09:00-10:00 e 10:00-11:00).
    CONSTRAINT ex_appointment_no_overlap EXCLUDE USING gist (
        clinic_id WITH =,
        professional_user_id WITH =,
        tstzrange(starts_at, ends_at, '[)') WITH &&
    ) WHERE (status <> 'CANCELED')
);

CREATE INDEX ix_appointment_clinic_prof_start ON appointment (clinic_id, professional_user_id, starts_at);
CREATE INDEX ix_appointment_clinic_patient_start ON appointment (clinic_id, patient_id, starts_at DESC);
