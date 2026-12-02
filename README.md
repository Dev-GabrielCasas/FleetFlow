# FleetFlow

SaaS multiempresa para controle de frota (equipamentos, produção, combustível e manutenção) de pequenas empresas de terraplenagem e transporte.

Stack: Java + Spring Boot (monolito modular), PostgreSQL com RLS, Flyway, Testcontainers.

## Pré-requisitos
- JDK (LTS vigente; o `pom.xml` usa `java.version` 25)
- Maven (só para gerar o wrapper na primeira vez)
- Docker

## Primeira vez
```bash
mvn wrapper:wrapper          # gera ./mvnw (commitar os arquivos gerados)
docker compose up -d         # Postgres local com os papéis fleetflow_owner / fleetflow_app
./mvnw verify                # compila e roda os testes (Testcontainers sobe um Postgres próprio)
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```
Saúde: http://localhost:8080/actuator/health

## Como o isolamento entre contas funciona
1. Toda tabela de negócio tem `account_id` e RLS forçado (`db/migration`).
2. A aplicação conecta com um papel sem privilégio de dono (`fleetflow_app`).
3. Todo acesso a dados passa por `AccountScope`, que grava o contexto da conta na transação.
4. `src/test/java/com/fleetflow/isolation` prova que a conta A não lê, edita nem apaga dados da B.

## Estrutura
- `accounts/` módulo (API pública na raiz; `internal/` é privado)
- `shared/db/` contexto da conta por transação
- `docs/adr/` decisões de arquitetura
