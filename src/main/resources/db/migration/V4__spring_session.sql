-- V4: sessões de login no Postgres (Spring Session JDBC).
-- Esquema oficial do Spring Session para PostgreSQL. Criamos aqui, com o papel dono, em vez de
-- deixar o Spring criar (initialize-schema: never), para o schema inteiro ficar sob o Flyway.
--
-- Sem RLS, por desenho (como as tabelas auth_*): o cookie de sessão é lido ANTES de sabermos a
-- conta. PRINCIPAL_NAME guarda o id do usuário: é o que permite apagar todas as sessões dele de
-- uma vez (usuário desativado perde o acesso na hora; troca de senha derruba as sessões).
CREATE TABLE spring_session (
    primary_id            char(36)     NOT NULL,
    session_id            char(36)     NOT NULL,
    creation_time         bigint       NOT NULL,
    last_access_time      bigint       NOT NULL,
    max_inactive_interval integer      NOT NULL,
    expiry_time           bigint       NOT NULL,
    principal_name        varchar(100),
    CONSTRAINT spring_session_pk PRIMARY KEY (primary_id)
);

CREATE UNIQUE INDEX spring_session_ix1 ON spring_session (session_id);
CREATE INDEX spring_session_ix2 ON spring_session (expiry_time);
CREATE INDEX spring_session_ix3 ON spring_session (principal_name);

CREATE TABLE spring_session_attributes (
    session_primary_id char(36)     NOT NULL,
    attribute_name     varchar(200) NOT NULL,
    attribute_bytes    bytea        NOT NULL,
    CONSTRAINT spring_session_attributes_pk PRIMARY KEY (session_primary_id, attribute_name),
    CONSTRAINT spring_session_attributes_fk FOREIGN KEY (session_primary_id)
        REFERENCES spring_session (primary_id) ON DELETE CASCADE
);

GRANT SELECT, INSERT, UPDATE, DELETE ON spring_session TO fleetflow_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON spring_session_attributes TO fleetflow_app;
