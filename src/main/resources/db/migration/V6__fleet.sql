-- V6: equipamentos e obras (RF-10, RF-11).
-- Roda como fleetflow_owner (Flyway).
--
-- Nada é apagado: equipamento e obra são DESATIVADOS (active = false), porque os apontamentos
-- de produção (próximos PRs) precisam continuar apontando para eles.

CREATE TABLE equipment (
    id          uuid          PRIMARY KEY,
    account_id  uuid          NOT NULL REFERENCES account (id),
    unit_id     uuid          NOT NULL,
    code        text          NOT NULL CHECK (length(btrim(code)) BETWEEN 1 AND 30),
    type        text          NOT NULL CHECK (type IN (
                    'ESCAVADEIRA', 'TRATOR_ESTEIRA', 'CARREGADEIRA', 'MOTONIVELADORA',
                    'RETROESCAVADEIRA', 'ROLO_COMPACTADOR', 'CAMINHAO', 'OUTRO')),
    model       text          CHECK (model IS NULL OR length(btrim(model)) BETWEEN 1 AND 60),
    -- Horímetro atual (horas). Os apontamentos vão atualizá-lo. Uma casa decimal, como no painel.
    hour_meter  numeric(9, 1) NOT NULL DEFAULT 0 CHECK (hour_meter >= 0),
    active      boolean       NOT NULL DEFAULT true,
    created_at  timestamptz   NOT NULL DEFAULT now(),
    UNIQUE (account_id, id),
    -- FK composta (ADR-003): o equipamento só pode apontar para uma unidade da MESMA conta.
    FOREIGN KEY (account_id, unit_id) REFERENCES unit (account_id, id)
);

-- "D4 01" e "d4 01" são o mesmo equipamento dentro da empresa.
CREATE UNIQUE INDEX equipment_code_per_account_key ON equipment (account_id, lower(code));

CREATE TABLE site (
    id         uuid        PRIMARY KEY,
    account_id uuid        NOT NULL REFERENCES account (id),
    name       text        NOT NULL CHECK (length(btrim(name)) BETWEEN 1 AND 80),
    active     boolean     NOT NULL DEFAULT true,
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (account_id, id)
);

CREATE UNIQUE INDEX site_name_per_account_key ON site (account_id, lower(name));

ALTER TABLE equipment ENABLE ROW LEVEL SECURITY;
ALTER TABLE equipment FORCE  ROW LEVEL SECURITY;
CREATE POLICY equipment_isolation ON equipment
    FOR ALL TO fleetflow_app
    USING      (account_id = app_account_id())
    WITH CHECK (account_id = app_account_id());

ALTER TABLE site ENABLE ROW LEVEL SECURITY;
ALTER TABLE site FORCE  ROW LEVEL SECURITY;
CREATE POLICY site_isolation ON site
    FOR ALL TO fleetflow_app
    USING      (account_id = app_account_id())
    WITH CHECK (account_id = app_account_id());

-- Sem DELETE: desativa, não apaga.
GRANT SELECT, INSERT, UPDATE ON equipment TO fleetflow_app;
GRANT SELECT, INSERT, UPDATE ON site TO fleetflow_app;
