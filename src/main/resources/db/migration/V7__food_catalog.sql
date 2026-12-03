-- RF-09 (parte 1): catálogo de alimentos importado de fontes externas.
-- O catálogo é um dado de referência global (sem dados de pacientes). Cada alimento aponta para a fonte e a versão
-- de onde veio. Alimentos próprios do consultório entram em uma migração futura.
-- Os valores nutricionais são por 100 g de parte comestível e servem à revisão do nutricionista.

CREATE TABLE food_source (
    code         varchar(40)  NOT NULL,
    version      varchar(40)  NOT NULL,
    name         varchar(200) NOT NULL,
    license      varchar(100) NOT NULL,
    url          varchar(300),
    imported_at  timestamptz  NOT NULL,
    CONSTRAINT pk_food_source PRIMARY KEY (code, version)
);

-- Nutrientes acompanhados. Um nutriente ausente em um alimento NÃO tem linha em food_nutrient (ausente ≠ zero).
CREATE TABLE nutrient (
    code         varchar(40)  PRIMARY KEY,
    name         varchar(100) NOT NULL,
    unit         varchar(10)  NOT NULL,
    usda_number  varchar(10)  NOT NULL UNIQUE,
    position     integer      NOT NULL UNIQUE
);

INSERT INTO nutrient (code, name, unit, usda_number, position) VALUES
    ('ENERGY_KCAL',   'Energia',               'kcal', '208', 1),
    ('PROTEIN',       'Proteína',              'g',    '203', 2),
    ('FAT',           'Lipídeos totais',       'g',    '204', 3),
    ('SATURATED_FAT', 'Gordura saturada',      'g',    '606', 4),
    ('CARBOHYDRATE',  'Carboidrato',           'g',    '205', 5),
    ('SUGARS',        'Açúcares totais',       'g',    '269', 6),
    ('FIBER',         'Fibra alimentar total', 'g',    '291', 7),
    ('CHOLESTEROL',   'Colesterol',            'mg',   '601', 8),
    ('SODIUM',        'Sódio',                 'mg',   '307', 9),
    ('CALCIUM',       'Cálcio',                'mg',   '301', 10),
    ('IRON',          'Ferro',                 'mg',   '303', 11),
    ('MAGNESIUM',     'Magnésio',              'mg',   '304', 12),
    ('POTASSIUM',     'Potássio',              'mg',   '306', 13),
    ('ZINC',          'Zinco',                 'mg',   '309', 14),
    ('VITAMIN_C',     'Vitamina C',            'mg',   '401', 15);

CREATE TABLE food (
    id              uuid         PRIMARY KEY,
    source_code     varchar(40)  NOT NULL,
    source_version  varchar(40)  NOT NULL,
    external_id     varchar(40)  NOT NULL,
    description     varchar(300) NOT NULL,
    search_name     varchar(300) NOT NULL,
    category        varchar(150),
    created_at      timestamptz  NOT NULL,
    CONSTRAINT fk_food_source FOREIGN KEY (source_code, source_version) REFERENCES food_source (code, version),
    -- Reimportar a mesma fonte e versão atualiza o alimento em vez de duplicá-lo.
    CONSTRAINT uq_food_external UNIQUE (source_code, source_version, external_id),
    CONSTRAINT ck_food_description CHECK (length(btrim(description)) > 0)
);

CREATE INDEX ix_food_search_name ON food (search_name text_pattern_ops);

CREATE TABLE food_nutrient (
    food_id         uuid          NOT NULL REFERENCES food (id) ON DELETE CASCADE,
    nutrient_code   varchar(40)   NOT NULL REFERENCES nutrient (code),
    amount_per_100g numeric(12, 4) NOT NULL,
    -- Como o valor foi obtido na fonte (ex.: A = analítico, NC = calculado, Z = assumido zero).
    derivation_code varchar(10),
    CONSTRAINT pk_food_nutrient PRIMARY KEY (food_id, nutrient_code),
    CONSTRAINT ck_food_nutrient_amount CHECK (amount_per_100g >= 0)
);

-- Medidas caseiras com o peso em gramas (ex.: 0,5 xícara = 114 g).
CREATE TABLE food_portion (
    food_id      uuid          NOT NULL REFERENCES food (id) ON DELETE CASCADE,
    position     integer       NOT NULL,
    amount       numeric(10, 3) NOT NULL,
    description  varchar(150)  NOT NULL,
    gram_weight  numeric(10, 2) NOT NULL,
    CONSTRAINT pk_food_portion PRIMARY KEY (food_id, position),
    CONSTRAINT ck_food_portion_amount CHECK (amount > 0),
    CONSTRAINT ck_food_portion_weight CHECK (gram_weight > 0)
);
