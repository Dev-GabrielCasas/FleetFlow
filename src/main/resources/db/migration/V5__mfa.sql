-- V5: verificação em duas etapas (TOTP) e códigos de recuperação.
--
-- mfa_secret_enc: segredo TOTP CIFRADO (AES-GCM, chave fora do banco). Não dá para guardar só o
--   hash, porque precisamos do segredo em claro para conferir o código de 6 dígitos.
--   Enquanto mfa_enabled_at é nulo, o segredo é "pendente": a pessoa ainda não provou que
--   configurou o aplicativo.
-- mfa_last_step: último intervalo de 30 s já aceito. Impede reaproveitar o mesmo código (replay).
ALTER TABLE app_user
    ADD COLUMN mfa_secret_enc text,
    ADD COLUMN mfa_enabled_at timestamptz,
    ADD COLUMN mfa_last_step  bigint;

-- Códigos de recuperação (uso único). Só o HASH é guardado. É tabela de negócio comum, COM RLS:
-- ela só é lida depois de sabermos a conta (a senha já foi aceita).
CREATE TABLE mfa_recovery_code (
    id         uuid        PRIMARY KEY,
    account_id uuid        NOT NULL,
    user_id    uuid        NOT NULL,
    code_hash  text        NOT NULL,
    used_at    timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY (account_id, user_id) REFERENCES app_user (account_id, id),
    UNIQUE (user_id, code_hash)
);

ALTER TABLE mfa_recovery_code ENABLE ROW LEVEL SECURITY;
ALTER TABLE mfa_recovery_code FORCE  ROW LEVEL SECURITY;
CREATE POLICY mfa_recovery_code_isolation ON mfa_recovery_code
    FOR ALL TO fleetflow_app
    USING      (account_id = app_account_id())
    WITH CHECK (account_id = app_account_id());

-- DELETE: ao redefinir o MFA de um usuário (perdeu o celular), os códigos antigos são apagados.
GRANT SELECT, INSERT, UPDATE, DELETE ON mfa_recovery_code TO fleetflow_app;
