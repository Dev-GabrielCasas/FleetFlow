-- V2: usuários, busca de login e tabelas de autenticação.
-- Roda como fleetflow_owner (Flyway).

-- ---------------------------------------------------------------------------
-- app_user (RLS por conta, como as demais tabelas de negócio).
-- Regra de identificação (ADR-008):
--   * ADMIN e MANAGER entram por e-mail (único em TODO o sistema).
--   * OPERATOR entra por usuário@slug-da-conta: o username é único só DENTRO da conta
--     e o e-mail é opcional (RF-20: operador pode não ter e-mail).
-- O nome é app_user porque "user" é palavra reservada no Postgres.
-- ---------------------------------------------------------------------------
CREATE TABLE app_user (
    id                   uuid        PRIMARY KEY,
    account_id           uuid        NOT NULL REFERENCES account (id),
    role                 text        NOT NULL CHECK (role IN ('ADMIN', 'MANAGER', 'OPERATOR')),
    email                text        CHECK (email = lower(email) AND length(email) <= 254),
    username             text        CHECK (username ~ '^[a-z0-9][a-z0-9._-]{1,28}[a-z0-9]$'),
    password_hash        text        NOT NULL,
    active               boolean     NOT NULL DEFAULT true,
    email_verified_at    timestamptz,
    must_change_password boolean     NOT NULL DEFAULT false,
    created_at           timestamptz NOT NULL DEFAULT now(),
    UNIQUE (account_id, id),
    CONSTRAINT app_user_login_key_by_role CHECK (
        (role = 'OPERATOR' AND username IS NOT NULL)
        OR (role <> 'OPERATOR' AND email IS NOT NULL AND username IS NULL)
    )
);

CREATE UNIQUE INDEX app_user_email_key
    ON app_user (email) WHERE email IS NOT NULL;
CREATE UNIQUE INDEX app_user_username_per_account_key
    ON app_user (account_id, username) WHERE username IS NOT NULL;

ALTER TABLE app_user ENABLE ROW LEVEL SECURITY;
ALTER TABLE app_user FORCE  ROW LEVEL SECURITY;
CREATE POLICY app_user_isolation ON app_user
    FOR ALL TO fleetflow_app
    USING      (account_id = app_account_id())
    WITH CHECK (account_id = app_account_id());

-- Sem DELETE: usuário é desativado (active = false), nunca apagado (preserva histórico).
GRANT SELECT, INSERT, UPDATE ON app_user TO fleetflow_app;

-- ---------------------------------------------------------------------------
-- Busca de login (o "ovo e a galinha" do multiempresa)
-- No login ainda não sabemos a conta, mas o RLS só deixa ler com o contexto da conta.
-- Solução: duas funções SECURITY DEFINER, que rodam com os privilégios do dono
-- (fleetflow_owner), cada uma devolvendo NO MÁXIMO uma linha, achada por chave exata.
-- O app não ganha permissão de listar usuários: só de perguntar "quem é este login?".
--
-- Como o dono também está sujeito ao RLS (FORCE), damos a ELE (e só a ele) uma política
-- de leitura. O papel da aplicação continua preso às políticas por conta.
-- ---------------------------------------------------------------------------
CREATE POLICY app_user_owner_lookup ON app_user
    FOR SELECT TO fleetflow_owner USING (true);
CREATE POLICY account_owner_lookup ON account
    FOR SELECT TO fleetflow_owner USING (true);

-- "confirmed": operador não tem e-mail para confirmar, então conta como confirmado.
CREATE FUNCTION find_login_by_email(p_email text)
RETURNS TABLE (
    login_user_id uuid, login_account_id uuid, login_role text, login_password_hash text,
    login_active boolean, login_confirmed boolean, login_must_change_password boolean)
LANGUAGE sql STABLE SECURITY DEFINER
SET search_path = public, pg_temp   -- obrigatório em SECURITY DEFINER: evita sequestro de search_path
AS $$
    SELECT u.id, u.account_id, u.role, u.password_hash, u.active,
           (u.role = 'OPERATOR' OR u.email_verified_at IS NOT NULL),
           u.must_change_password
      FROM app_user u
     WHERE u.email = lower(p_email)
$$;

CREATE FUNCTION find_login_by_username(p_username text, p_slug text)
RETURNS TABLE (
    login_user_id uuid, login_account_id uuid, login_role text, login_password_hash text,
    login_active boolean, login_confirmed boolean, login_must_change_password boolean)
LANGUAGE sql STABLE SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
    SELECT u.id, u.account_id, u.role, u.password_hash, u.active,
           (u.role = 'OPERATOR' OR u.email_verified_at IS NOT NULL),
           u.must_change_password
      FROM app_user u
      JOIN account a ON a.id = u.account_id
     WHERE u.username = lower(p_username)
       AND a.slug = lower(p_slug)
       AND u.role = 'OPERATOR'
$$;

REVOKE ALL ON FUNCTION find_login_by_email(text) FROM PUBLIC;
REVOKE ALL ON FUNCTION find_login_by_username(text, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION find_login_by_email(text) TO fleetflow_app;
GRANT EXECUTE ON FUNCTION find_login_by_username(text, text) TO fleetflow_app;

-- ---------------------------------------------------------------------------
-- Tabelas de autenticação: prefixo "auth_", SEM RLS, usadas só pelo módulo identity
-- e pelo limitador de tentativas. Não têm contexto de conta porque são consultadas ANTES
-- de saber a conta (clique no link do e-mail, tentativa de login).
-- ---------------------------------------------------------------------------

-- Tokens de uso único (confirmação de e-mail e recuperação de senha).
-- Guardamos só o HASH do token: se o banco vazar, os links não funcionam.
CREATE TABLE auth_email_token (
    id         uuid        PRIMARY KEY,
    token_hash text        NOT NULL UNIQUE,
    purpose    text        NOT NULL CHECK (purpose IN ('EMAIL_CONFIRMATION', 'PASSWORD_RESET')),
    user_id    uuid        NOT NULL,
    account_id uuid        NOT NULL,
    expires_at timestamptz NOT NULL,
    used_at    timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    -- FK composta: o usuário TEM que pertencer à conta informada.
    FOREIGN KEY (account_id, user_id) REFERENCES app_user (account_id, id)
);
CREATE INDEX auth_email_token_user_purpose_idx ON auth_email_token (user_id, purpose);

-- Limitador de tentativas (janela fixa) no próprio Postgres, sem Redis.
-- "bucket" identifica o que é limitado: ex. 'login:ip:1.2.3.4' ou 'signup:ip:1.2.3.4'.
CREATE TABLE auth_rate_limit (
    bucket       text        PRIMARY KEY,
    attempts     integer     NOT NULL,
    window_start timestamptz NOT NULL
);

GRANT SELECT, INSERT, UPDATE ON auth_email_token TO fleetflow_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON auth_rate_limit TO fleetflow_app;
