-- RF-09 (parte 3): alimentos próprios do consultório.
-- Alimentos importados (USDA, etc.) têm clinic_id IS NULL e ficam visíveis a todos os consultórios.
-- Alimentos próprios têm clinic_id preenchido, source_code = 'CLINIC_CUSTOM', versão inicial '1' (incrementada a cada
-- edição) e ficam isolados por consultório.

ALTER TABLE food
    ADD COLUMN clinic_id uuid REFERENCES clinic (id),
    ADD COLUMN created_by uuid,
    ADD COLUMN updated_at timestamptz,
    ADD COLUMN row_version bigint NOT NULL DEFAULT 0;

UPDATE food SET updated_at = created_at;

ALTER TABLE food
    ALTER COLUMN updated_at SET NOT NULL,
    ALTER COLUMN external_id DROP NOT NULL,
    DROP CONSTRAINT uq_food_external,
    DROP CONSTRAINT fk_food_source,
    ADD CONSTRAINT fk_food_created_by FOREIGN KEY (clinic_id, created_by)
        REFERENCES clinic_membership (clinic_id, user_id),
    ADD CONSTRAINT ck_food_ownership CHECK (
        (clinic_id IS NULL AND external_id IS NOT NULL AND created_by IS NULL)
        OR (clinic_id IS NOT NULL AND external_id IS NULL AND created_by IS NOT NULL
            AND source_code = 'CLINIC_CUSTOM')),
    ADD CONSTRAINT ck_food_source_version CHECK (length(btrim(source_version)) > 0);

-- Reimportação idempotente continua valendo para alimentos externos (clinic_id IS NULL).
CREATE UNIQUE INDEX uq_food_external ON food (source_code, source_version, external_id) WHERE clinic_id IS NULL;
CREATE INDEX ix_food_clinic_search ON food (clinic_id, search_name text_pattern_ops) WHERE clinic_id IS NOT NULL;

ALTER TABLE food_portion
    ADD CONSTRAINT ck_food_portion_description CHECK (length(btrim(description)) > 0);

-- Mantém a integridade referencial com food_source para alimentos externos (globais).
CREATE FUNCTION check_external_food_source() RETURNS trigger AS $$
BEGIN
    IF NEW.clinic_id IS NULL AND NOT EXISTS (
        SELECT 1 FROM food_source WHERE code = NEW.source_code AND version = NEW.source_version
    ) THEN
        RAISE EXCEPTION 'external food source (%, %) not found in food_source', NEW.source_code, NEW.source_version;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_food_external_source
    BEFORE INSERT OR UPDATE OF clinic_id, source_code, source_version ON food
    FOR EACH ROW EXECUTE FUNCTION check_external_food_source();

CREATE FUNCTION protect_food_source_in_use() RETURNS trigger AS $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM food WHERE clinic_id IS NULL AND source_code = OLD.code AND source_version = OLD.version
    ) THEN
        RAISE EXCEPTION 'food_source (%, %) is referenced by external foods', OLD.code, OLD.version;
    END IF;
    RETURN CASE WHEN TG_OP = 'DELETE' THEN OLD ELSE NEW END;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_food_source_protect
    BEFORE UPDATE OF code, version OR DELETE ON food_source
    FOR EACH ROW EXECUTE FUNCTION protect_food_source_in_use();

-- Defesa no banco: um plano alimentar só pode referenciar alimentos globais ou do próprio consultório.
CREATE FUNCTION check_diet_plan_food_clinic() RETURNS trigger AS $$
DECLARE
    food_clinic uuid;
BEGIN
    IF NEW.catalog_food_id IS NULL THEN
        RETURN NEW;
    END IF;
    SELECT clinic_id INTO food_clinic FROM food WHERE id = NEW.catalog_food_id;
    IF food_clinic IS NOT NULL AND food_clinic <> NEW.clinic_id THEN
        RAISE EXCEPTION 'catalog food % belongs to another clinic', NEW.catalog_food_id;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_item_food_clinic
    BEFORE INSERT OR UPDATE OF catalog_food_id, clinic_id ON diet_plan_item
    FOR EACH ROW EXECUTE FUNCTION check_diet_plan_food_clinic();

CREATE TRIGGER trg_substitution_food_clinic
    BEFORE INSERT OR UPDATE OF catalog_food_id, clinic_id ON diet_plan_substitution
    FOR EACH ROW EXECUTE FUNCTION check_diet_plan_food_clinic();
