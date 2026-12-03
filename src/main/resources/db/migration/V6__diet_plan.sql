-- RF-05 / RF-06: planos alimentares.
-- Um plano nasce como rascunho (DRAFT), editável. Ao ser publicado vira uma versão numerada (1, 2, 3...)
-- e imutável. No máximo uma versão vigente (is_current) por paciente, garantido por índice único parcial.
CREATE TABLE diet_plan (
    id                uuid         PRIMARY KEY,
    clinic_id         uuid         NOT NULL,
    patient_id        uuid         NOT NULL,
    status            varchar(20)  NOT NULL,
    version_number    integer,
    is_current        boolean      NOT NULL DEFAULT false,
    title             varchar(200) NOT NULL,
    guidance          text,
    based_on_plan_id  uuid,
    created_by        uuid         NOT NULL,
    created_at        timestamptz  NOT NULL,
    updated_at        timestamptz  NOT NULL,
    published_by      uuid,
    published_at      timestamptz,
    row_version       bigint       NOT NULL,
    CONSTRAINT uq_diet_plan_clinic_id UNIQUE (clinic_id, id),
    CONSTRAINT uq_diet_plan_version_number UNIQUE (clinic_id, patient_id, version_number),
    CONSTRAINT fk_diet_plan_patient FOREIGN KEY (clinic_id, patient_id) REFERENCES patient (clinic_id, id),
    CONSTRAINT fk_diet_plan_created_by FOREIGN KEY (clinic_id, created_by)
        REFERENCES clinic_membership (clinic_id, user_id),
    CONSTRAINT fk_diet_plan_published_by FOREIGN KEY (clinic_id, published_by)
        REFERENCES clinic_membership (clinic_id, user_id),
    CONSTRAINT fk_diet_plan_based_on FOREIGN KEY (clinic_id, based_on_plan_id) REFERENCES diet_plan (clinic_id, id),
    CONSTRAINT ck_diet_plan_status CHECK (status IN ('DRAFT', 'PUBLISHED')),
    CONSTRAINT ck_diet_plan_state CHECK (
        (status = 'DRAFT' AND version_number IS NULL AND published_by IS NULL AND published_at IS NULL
            AND NOT is_current)
        OR (status = 'PUBLISHED' AND version_number > 0 AND published_by IS NOT NULL AND published_at IS NOT NULL)),
    CONSTRAINT ck_diet_plan_title CHECK (length(btrim(title)) > 0),
    CONSTRAINT ck_diet_plan_guidance_size CHECK (coalesce(length(guidance), 0) <= 20000)
);

-- Regra central do RF-06: no máximo uma versão vigente por paciente, mesmo sob concorrência.
CREATE UNIQUE INDEX uq_diet_plan_current ON diet_plan (patient_id) WHERE is_current;
CREATE INDEX ix_diet_plan_patient ON diet_plan (clinic_id, patient_id, status);

CREATE TABLE diet_plan_meal (
    id           uuid          PRIMARY KEY,
    clinic_id    uuid          NOT NULL,
    plan_id      uuid          NOT NULL,
    position     integer       NOT NULL,
    name         varchar(100)  NOT NULL,
    time_of_day  time,
    notes        varchar(2000),
    CONSTRAINT uq_meal_clinic_id UNIQUE (clinic_id, id),
    CONSTRAINT uq_meal_position UNIQUE (plan_id, position),
    CONSTRAINT fk_meal_plan FOREIGN KEY (clinic_id, plan_id) REFERENCES diet_plan (clinic_id, id) ON DELETE CASCADE,
    CONSTRAINT ck_meal_position CHECK (position >= 0),
    CONSTRAINT ck_meal_name CHECK (length(btrim(name)) > 0)
);

CREATE TABLE diet_plan_item (
    id                 uuid          PRIMARY KEY,
    clinic_id          uuid          NOT NULL,
    meal_id            uuid          NOT NULL,
    position           integer       NOT NULL,
    food_name          varchar(200)  NOT NULL,
    quantity           numeric(8, 2) NOT NULL,
    unit               varchar(20)   NOT NULL,
    household_measure  varchar(100),
    notes              varchar(1000),
    CONSTRAINT uq_item_clinic_id UNIQUE (clinic_id, id),
    CONSTRAINT uq_item_position UNIQUE (meal_id, position),
    CONSTRAINT fk_item_meal FOREIGN KEY (clinic_id, meal_id) REFERENCES diet_plan_meal (clinic_id, id) ON DELETE CASCADE,
    CONSTRAINT ck_item_position CHECK (position >= 0),
    CONSTRAINT ck_item_quantity CHECK (quantity > 0),
    CONSTRAINT ck_item_food_name CHECK (length(btrim(food_name)) > 0),
    CONSTRAINT ck_item_unit CHECK (unit IN ('GRAM', 'MILLILITER', 'UNIT', 'SLICE', 'TABLESPOON', 'TEASPOON', 'CUP',
                                            'GLASS', 'PORTION'))
);

-- Substituições opcionais de um item (alternativas equivalentes).
CREATE TABLE diet_plan_substitution (
    id                 uuid          PRIMARY KEY,
    clinic_id          uuid          NOT NULL,
    item_id            uuid          NOT NULL,
    position           integer       NOT NULL,
    food_name          varchar(200)  NOT NULL,
    quantity           numeric(8, 2) NOT NULL,
    unit               varchar(20)   NOT NULL,
    household_measure  varchar(100),
    notes              varchar(1000),
    CONSTRAINT uq_substitution_position UNIQUE (item_id, position),
    CONSTRAINT fk_substitution_item FOREIGN KEY (clinic_id, item_id) REFERENCES diet_plan_item (clinic_id, id)
        ON DELETE CASCADE,
    CONSTRAINT ck_substitution_position CHECK (position >= 0),
    CONSTRAINT ck_substitution_quantity CHECK (quantity > 0),
    CONSTRAINT ck_substitution_food_name CHECK (length(btrim(food_name)) > 0),
    CONSTRAINT ck_substitution_unit CHECK (unit IN ('GRAM', 'MILLILITER', 'UNIT', 'SLICE', 'TABLESPOON', 'TEASPOON',
                                                    'CUP', 'GLASS', 'PORTION'))
);

-- Defesa no banco: versões publicadas são imutáveis.
-- Numa versão publicada só pode mudar: is_current de true para false (quando outra versão a substitui),
-- updated_at e row_version. Ela também não pode ser apagada.
CREATE FUNCTION protect_published_diet_plan() RETURNS trigger AS $$
BEGIN
    IF OLD.status <> 'PUBLISHED' THEN
        RETURN CASE WHEN TG_OP = 'DELETE' THEN OLD ELSE NEW END;
    END IF;
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'published diet plan % cannot be deleted', OLD.id;
    END IF;
    IF NEW.status IS DISTINCT FROM OLD.status
        OR NEW.version_number IS DISTINCT FROM OLD.version_number
        OR NEW.title IS DISTINCT FROM OLD.title
        OR NEW.guidance IS DISTINCT FROM OLD.guidance
        OR NEW.patient_id IS DISTINCT FROM OLD.patient_id
        OR NEW.clinic_id IS DISTINCT FROM OLD.clinic_id
        OR NEW.based_on_plan_id IS DISTINCT FROM OLD.based_on_plan_id
        OR NEW.created_by IS DISTINCT FROM OLD.created_by
        OR NEW.created_at IS DISTINCT FROM OLD.created_at
        OR NEW.published_by IS DISTINCT FROM OLD.published_by
        OR NEW.published_at IS DISTINCT FROM OLD.published_at
        OR (NEW.is_current AND NOT OLD.is_current) THEN
        RAISE EXCEPTION 'published diet plan % is immutable', OLD.id;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_diet_plan_published_immutable
    BEFORE UPDATE OR DELETE ON diet_plan
    FOR EACH ROW EXECUTE FUNCTION protect_published_diet_plan();

-- Refeições, itens e substituições só mudam enquanto o plano é rascunho.
-- (Se o plano já não existe, a linha está sendo apagada em cascata a partir de um rascunho.)
CREATE FUNCTION diet_plan_status_of_meal(p_meal_id uuid) RETURNS varchar AS $$
    SELECT p.status FROM diet_plan_meal m JOIN diet_plan p ON p.id = m.plan_id WHERE m.id = p_meal_id;
$$ LANGUAGE sql STABLE;

CREATE FUNCTION protect_published_meal() RETURNS trigger AS $$
DECLARE
    plan_status varchar;
BEGIN
    SELECT status INTO plan_status FROM diet_plan
    WHERE id = CASE WHEN TG_OP = 'INSERT' THEN NEW.plan_id ELSE OLD.plan_id END;
    IF plan_status = 'PUBLISHED' THEN
        RAISE EXCEPTION 'meals of a published diet plan are immutable';
    END IF;
    RETURN CASE WHEN TG_OP = 'DELETE' THEN OLD ELSE NEW END;
END;
$$ LANGUAGE plpgsql;

CREATE FUNCTION protect_published_item() RETURNS trigger AS $$
BEGIN
    IF diet_plan_status_of_meal(CASE WHEN TG_OP = 'INSERT' THEN NEW.meal_id ELSE OLD.meal_id END) = 'PUBLISHED' THEN
        RAISE EXCEPTION 'items of a published diet plan are immutable';
    END IF;
    RETURN CASE WHEN TG_OP = 'DELETE' THEN OLD ELSE NEW END;
END;
$$ LANGUAGE plpgsql;

CREATE FUNCTION protect_published_substitution() RETURNS trigger AS $$
DECLARE
    parent_meal uuid;
BEGIN
    SELECT meal_id INTO parent_meal FROM diet_plan_item
    WHERE id = CASE WHEN TG_OP = 'INSERT' THEN NEW.item_id ELSE OLD.item_id END;
    IF diet_plan_status_of_meal(parent_meal) = 'PUBLISHED' THEN
        RAISE EXCEPTION 'substitutions of a published diet plan are immutable';
    END IF;
    RETURN CASE WHEN TG_OP = 'DELETE' THEN OLD ELSE NEW END;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_meal_published_immutable
    BEFORE INSERT OR UPDATE OR DELETE ON diet_plan_meal
    FOR EACH ROW EXECUTE FUNCTION protect_published_meal();
CREATE TRIGGER trg_item_published_immutable
    BEFORE INSERT OR UPDATE OR DELETE ON diet_plan_item
    FOR EACH ROW EXECUTE FUNCTION protect_published_item();
CREATE TRIGGER trg_substitution_published_immutable
    BEFORE INSERT OR UPDATE OR DELETE ON diet_plan_substitution
    FOR EACH ROW EXECUTE FUNCTION protect_published_substitution();
