-- V8: empresas do grupo (unidades/CNPJs) gerenciáveis pelo administrador (RF-09).
-- Roda como fleetflow_owner (Flyway).
--
-- "Empresa" na tela = "unit" no banco. O equipamento já aponta para a unidade (V6, FK composta).
-- Aqui só endurecemos as regras: nome único por conta e CNPJ (14 dígitos) único por conta.
ALTER TABLE unit
    ADD CONSTRAINT unit_name_max_length CHECK (length(btrim(name)) <= 80),
    ADD CONSTRAINT unit_cnpj_format CHECK (cnpj IS NULL OR cnpj ~ '^[0-9]{14}$');

CREATE UNIQUE INDEX unit_name_per_account_key ON unit (account_id, lower(name));
CREATE UNIQUE INDEX unit_cnpj_per_account_key ON unit (account_id, cnpj) WHERE cnpj IS NOT NULL;
