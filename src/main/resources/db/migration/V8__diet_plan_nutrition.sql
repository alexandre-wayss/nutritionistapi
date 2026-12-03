-- RF-09 (parte 2): itens e substituições do plano podem apontar para um alimento do catálogo e guardar uma
-- CÓPIA dos nutrientes calculados (nutrition). A cópia é o que torna um plano publicado independente de
-- futuras importações do catálogo; os gatilhos da V6 já a mantêm imutável em planos publicados.
-- catalog_food_id não tem ON DELETE CASCADE: um alimento em uso por um plano não pode ser apagado.
ALTER TABLE diet_plan_item
    ADD COLUMN catalog_food_id uuid REFERENCES food (id),
    ADD COLUMN catalog_portion_position integer,
    ADD COLUMN gram_weight numeric(10, 2),
    ADD COLUMN nutrition jsonb,
    ADD CONSTRAINT ck_item_gram_weight CHECK (gram_weight BETWEEN 0.01 AND 100000),
    ADD CONSTRAINT ck_item_catalog_portion CHECK (catalog_portion_position > 0),
    ADD CONSTRAINT ck_item_weight_or_portion CHECK (catalog_portion_position IS NULL OR gram_weight IS NULL),
    ADD CONSTRAINT ck_item_portion_needs_food CHECK (catalog_portion_position IS NULL OR catalog_food_id IS NOT NULL);

ALTER TABLE diet_plan_substitution
    ADD COLUMN catalog_food_id uuid REFERENCES food (id),
    ADD COLUMN catalog_portion_position integer,
    ADD COLUMN gram_weight numeric(10, 2),
    ADD COLUMN nutrition jsonb,
    ADD CONSTRAINT ck_substitution_gram_weight CHECK (gram_weight BETWEEN 0.01 AND 100000),
    ADD CONSTRAINT ck_substitution_catalog_portion CHECK (catalog_portion_position > 0),
    ADD CONSTRAINT ck_substitution_weight_or_portion CHECK (catalog_portion_position IS NULL OR gram_weight IS NULL),
    ADD CONSTRAINT ck_substitution_portion_needs_food CHECK (catalog_portion_position IS NULL OR catalog_food_id IS NOT NULL);

CREATE INDEX ix_item_catalog_food ON diet_plan_item (catalog_food_id) WHERE catalog_food_id IS NOT NULL;
CREATE INDEX ix_substitution_catalog_food ON diet_plan_substitution (catalog_food_id) WHERE catalog_food_id IS NOT NULL;
