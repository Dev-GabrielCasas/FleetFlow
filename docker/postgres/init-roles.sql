-- Papéis do banco do FleetFlow.
-- Este script é usado pelo docker-compose (dev) E pelos testes (Testcontainers),
-- então os dois ambientes têm exatamente a mesma configuração de segurança.
--
-- ATENÇÃO: as senhas abaixo são SÓ para desenvolvimento local e testes.
-- Em produção os papéis são criados à parte, com segredos vindos do ambiente.

-- Dono do schema: roda as migrations (Flyway). A aplicação NÃO conecta com ele.
CREATE ROLE fleetflow_owner LOGIN PASSWORD 'owner_dev_only' NOSUPERUSER NOBYPASSRLS;

-- Papel da aplicação: sem privilégio de dono, sem BYPASSRLS.
-- É por isso que o RLS realmente vale para o código da aplicação.
CREATE ROLE fleetflow_app LOGIN PASSWORD 'app_dev_only' NOSUPERUSER NOBYPASSRLS;

-- No PostgreSQL 15+ o schema public não deixa mais qualquer um criar objetos.
GRANT ALL ON SCHEMA public TO fleetflow_owner;
GRANT USAGE ON SCHEMA public TO fleetflow_app;
