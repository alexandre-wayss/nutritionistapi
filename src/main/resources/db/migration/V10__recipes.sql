-- RF-09 (parte 4): receitas próprias do consultório e ligação com planos alimentares.
-- Cada receita pertence a um consultório, combina alimentos do catálogo (globais ou do próprio consultório) e informa
-- rendimento em porções. A composição total e por porção é calculada a partir do catálogo.

CREATE TABLE recipe (
    id                 uuid          PRIMARY KEY,
    clinic_id          uuid          NOT NULL REFERENCES clinic (id),
    created_by         uuid          NOT NULL,
    source_code        varchar(40)   NOT NULL,
    source_version     varchar(40)   NOT NULL,
    name               varchar(200)  NOT NULL,
    search_name        varchar(200)  NOT NULL,
    preparation        varchar(5000),
    yield_portions     numeric(8, 2) NOT NULL,
    yield_description  varchar(100),
    created_at         timestamptz   NOT NULL,
    updated_at         timestamptz   NOT NULL,
    row_version        bigint        NOT NULL DEFAULT 0,
    CONSTRAINT uq_recipe_clinic_id UNIQUE (clinic_id, id),
    CONSTRAINT fk_recipe_created_by FOREIGN KEY (clinic_id, created_by)
        REFERENCES clinic_membership (clinic_id, user_id),
    CONSTRAINT ck_recipe_source CHECK (source_code = 'CLINIC_RECIPE' AND length(btrim(source_version)) > 0),
    CONSTRAINT ck_recipe_name CHECK (length(btrim(name)) > 0),
    CONSTRAINT ck_recipe_yield CHECK (yield_portions > 0)
);

CREATE INDEX ix_recipe_clinic_search ON recipe (clinic_id, search_name text_pattern_ops);

CREATE TABLE recipe_ingredient (
    recipe_id                 uuid           NOT NULL REFERENCES recipe (id) ON DELETE CASCADE,
    position                  integer        NOT NULL,
    food_id                   uuid           NOT NULL REFERENCES food (id),
    grams                     numeric(10, 2) NOT NULL,
    catalog_portion_position  integer,
    portion_quantity          numeric(8, 2),
    notes                     varchar(300),
    CONSTRAINT pk_recipe_ingredient PRIMARY KEY (recipe_id, position),
    CONSTRAINT ck_recipe_ingredient_position CHECK (position > 0),
    CONSTRAINT ck_recipe_ingredient_grams CHECK (grams BETWEEN 0.01 AND 100000),
    CONSTRAINT ck_recipe_ingredient_portion CHECK (
        (catalog_portion_position IS NULL AND portion_quantity IS NULL)
        OR (catalog_portion_position > 0 AND portion_quantity > 0))
);

CREATE INDEX ix_recipe_ingredient_food ON recipe_ingredient (food_id);

-- Defesa no banco: uma receita só pode usar alimentos globais ou do mesmo consultório.
CREATE FUNCTION check_recipe_ingredient_food_clinic() RETURNS trigger AS $$
DECLARE
    recipe_clinic uuid;
    food_clinic uuid;
BEGIN
    SELECT clinic_id INTO recipe_clinic FROM recipe WHERE id = NEW.recipe_id;
    SELECT clinic_id INTO food_clinic FROM food WHERE id = NEW.food_id;
    IF food_clinic IS NOT NULL AND food_clinic <> recipe_clinic THEN
        RAISE EXCEPTION 'catalog food % belongs to another clinic', NEW.food_id;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_recipe_ingredient_food_clinic
    BEFORE INSERT OR UPDATE OF recipe_id, food_id ON recipe_ingredient
    FOR EACH ROW EXECUTE FUNCTION check_recipe_ingredient_food_clinic();

-- Itens e substituições de planos podem apontar para um alimento (catalog_food_id) OU para uma receita (recipe_id).
-- A FK composta (clinic_id, recipe_id) garante isolamento entre consultórios e impede apagar receita em uso.
ALTER TABLE diet_plan_item
    ADD COLUMN recipe_id uuid,
    ADD CONSTRAINT fk_item_recipe FOREIGN KEY (clinic_id, recipe_id) REFERENCES recipe (clinic_id, id),
    ADD CONSTRAINT ck_item_food_or_recipe CHECK (catalog_food_id IS NULL OR recipe_id IS NULL);

ALTER TABLE diet_plan_substitution
    ADD COLUMN recipe_id uuid,
    ADD CONSTRAINT fk_substitution_recipe FOREIGN KEY (clinic_id, recipe_id) REFERENCES recipe (clinic_id, id),
    ADD CONSTRAINT ck_substitution_food_or_recipe CHECK (catalog_food_id IS NULL OR recipe_id IS NULL);

CREATE INDEX ix_item_recipe ON diet_plan_item (recipe_id) WHERE recipe_id IS NOT NULL;
CREATE INDEX ix_substitution_recipe ON diet_plan_substitution (recipe_id) WHERE recipe_id IS NOT NULL;
