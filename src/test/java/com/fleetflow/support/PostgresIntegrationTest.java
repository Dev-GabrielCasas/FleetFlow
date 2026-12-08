package com.fleetflow.support;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.MountableFile;

/**
 * Base dos testes de integração: sobe um PostgreSQL REAL em Docker (uma vez por execução).
 *
 * <p>Por que não H2/mock? RLS, CHECK e FKs compostas são recursos do PostgreSQL. Com mock, o teste
 * de isolamento passaria sem provar nada.
 *
 * <p>O container roda o MESMO init-roles.sql do docker-compose, então a aplicação conecta com o
 * papel restrito (fleetflow_app), exatamente como em produção. Os testes de isolamento só valem
 * se for assim.
 */
@SpringBootTest
@Import(TestEmailConfig.class)
public abstract class PostgresIntegrationTest {

  // Container "singleton": iniciado uma vez e reaproveitado por todas as classes de teste.
  // O Testcontainers encerra o container sozinho ao fim da JVM.
  static final GenericContainer<?> POSTGRES =
      new GenericContainer<>("postgres:17")
          .withEnv("POSTGRES_DB", "fleetflow")
          .withEnv("POSTGRES_PASSWORD", "postgres")
          .withExposedPorts(5432)
          .withCopyFileToContainer(
              MountableFile.forHostPath("docker/postgres/init-roles.sql"),
              "/docker-entrypoint-initdb.d/01-init-roles.sql")
          // A imagem do Postgres imprime "ready to accept connections" 2 vezes: uma do servidor
          // temporário da inicialização e outra do definitivo. Esperamos pela segunda.
          .waitingFor(Wait.forLogMessage(".*database system is ready to accept connections.*\\n", 2));

  static {
    POSTGRES.start();
  }

  @DynamicPropertySource
  static void databaseProperties(DynamicPropertyRegistry registry) {
    String url =
        "jdbc:postgresql://" + POSTGRES.getHost() + ":" + POSTGRES.getMappedPort(5432) + "/fleetflow";
    registry.add("spring.datasource.url", () -> url);
    registry.add("spring.datasource.username", () -> "fleetflow_app");
    registry.add("spring.datasource.password", () -> "app_dev_only");
    registry.add("spring.flyway.url", () -> url);
    registry.add("spring.flyway.user", () -> "fleetflow_owner");
    registry.add("spring.flyway.password", () -> "owner_dev_only");
    // Configurações exigidas pela aplicação (sem valor padrão de propósito). O e-mail nunca sai de
    // verdade: o TestEmailConfig troca o remetente por um gravador.
    registry.add("spring.mail.host", () -> "localhost");
    registry.add("fleetflow.public-base-url", () -> "http://localhost:8080");
    // Chave de teste do MFA (32 bytes em Base64). Não é segredo: existe só para os testes.
    registry.add("fleetflow.mfa.encryption-key", () -> "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=");
    registry.add("fleetflow.mail.from", () -> "FleetFlow <teste@fleetflow.local>");
  }
}
