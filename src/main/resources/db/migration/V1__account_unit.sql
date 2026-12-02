-- V1: Conta, Unidade e a base do isolamento multiempresa (RLS).
-- Roda como fleetflow_owner (Flyway).

-- ---------------------------------------------------------------------------
-- Contexto da conta
-- A aplicação, no início de cada transação, executa:
--     SELECT set_config('app.account_id', '<uuid da conta>', true);
-- (o "true" torna o valor local à transação, o equivalente a SET LOCAL).
-- Esta função lê esse valor. Sem contexto, devolve NULL, e "id = NULL" nunca é
-- verdadeiro: a consulta retorna vazio (US-05: "sem contexto, retorna vazio").
-- NULLIF cobre o caso de a conexão do pool devolver '' depois de uma transação anterior.
-- ---------------------------------------------------------------------------
CREATE FUNCTION app_account_id() RETURNS uuid
    LANGUAGE sql STABLE
AS $$ SELECT NULLIF(current_setting('app.account_id', true), '')::uuid $$;

-- ---------------------------------------------------------------------------
-- account: a conta (grupo). O slug identifica a empresa no login do operador
-- (ADR-008: joao@terra-alfa), por isso o formato é restrito e único no sistema.
-- ---------------------------------------------------------------------------
CREATE TABLE account (
    id            uuid        PRIMARY KEY,
    slug          text        NOT NULL UNIQUE
                  CHECK (slug ~ '^[a-z0-9][a-z0-9-]{1,38}[a-z0-9]$'),
    name          text        NOT NULL CHECK (length(btrim(name)) > 0),
    max_equipment integer     NOT NULL DEFAULT 30 CHECK (max_equipment > 0),  -- RF-08
    created_at    timestamptz NOT NULL DEFAULT now()
);

-- ---------------------------------------------------------------------------
-- unit: Unidade (CNPJ) dentro da conta (RF-09 / ADR-003).
-- UNIQUE (account_id, id) permite, nas próximas tabelas, FKs compostas
-- (account_id, unit_id) que impedem referência entre contas diferentes.
-- ---------------------------------------------------------------------------
CREATE TABLE unit (
    id         uuid        PRIMARY KEY,
    account_id uuid        NOT NULL REFERENCES account (id),
    name       text        NOT NULL CHECK (length(btrim(name)) > 0),
    cnpj       text,
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (account_id, id)
);

-- ---------------------------------------------------------------------------
-- RLS
-- ENABLE liga a política; FORCE faz valer até para o dono da tabela (cinto e suspensório:
-- se alguém usar o papel errado por engano, o isolamento continua valendo).
-- USING  = quais linhas a consulta enxerga/altera/apaga.
-- WITH CHECK = quais linhas podem ser gravadas (impede inserir/mover para outra conta).
-- ---------------------------------------------------------------------------
ALTER TABLE account ENABLE ROW LEVEL SECURITY;
ALTER TABLE account FORCE  ROW LEVEL SECURITY;
CREATE POLICY account_isolation ON account
    FOR ALL TO fleetflow_app
    USING      (id = app_account_id())
    WITH CHECK (id = app_account_id());

ALTER TABLE unit ENABLE ROW LEVEL SECURITY;
ALTER TABLE unit FORCE  ROW LEVEL SECURITY;
CREATE POLICY unit_isolation ON unit
    FOR ALL TO fleetflow_app
    USING      (account_id = app_account_id())
    WITH CHECK (account_id = app_account_id());

-- ---------------------------------------------------------------------------
-- Privilégios do papel da aplicação: só o necessário (sem DELETE em account).
-- Toda tabela nova precisa do seu GRANT explícito: esquecer dá erro óbvio, não brecha.
-- ---------------------------------------------------------------------------
GRANT SELECT, INSERT, UPDATE ON account TO fleetflow_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON unit TO fleetflow_app;
