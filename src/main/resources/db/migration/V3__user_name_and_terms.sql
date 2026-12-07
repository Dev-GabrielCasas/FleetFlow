-- V3: nome do usuário e aceite dos Termos (LGPD).
-- Nome, e-mail e papel são os únicos dados pessoais coletados no MVP.
-- Colunas opcionais no banco; a obrigatoriedade para novos cadastros é regra do serviço.
ALTER TABLE app_user
    ADD COLUMN full_name         text CHECK (full_name IS NULL OR length(btrim(full_name)) > 0),
    ADD COLUMN terms_version     text,
    ADD COLUMN terms_accepted_at timestamptz;
