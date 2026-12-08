# FleetFlow

SaaS multiempresa para controle de frota (equipamentos, produção, combustível e manutenção) de pequenas empresas de terraplenagem e transporte.

Stack: Java + Spring Boot (monolito modular), PostgreSQL com RLS, Flyway, Thymeleaf, Testcontainers.

## Pré-requisitos
- JDK (LTS vigente; o `pom.xml` usa `java.version` 25)
- Docker (Docker Desktop no Windows, com WSL2)

## Rodando localmente
```powershell
docker compose up -d     # Postgres (5432) e Mailpit (SMTP 1025, interface 8025)
./mvnw verify            # compila e roda os testes (o Testcontainers sobe um Postgres próprio)
./mvnw spring-boot:run "-Dspring-boot.run.profiles=local"
```
- Aplicação: http://localhost:8080 (tela de entrada; "Criar conta da empresa" leva ao cadastro)
- E-mails enviados pela aplicação (links de confirmação): http://localhost:8025
- Saúde: http://localhost:8080/actuator/health

## Variáveis de ambiente (produção)
`DB_URL`, `DB_APP_PASSWORD`, `DB_OWNER_PASSWORD` (e opcionalmente `DB_APP_USER`, `DB_OWNER_USER`);
`MAIL_HOST`, `MAIL_FROM` (e `MAIL_PORT`, `MAIL_USER`, `MAIL_PASSWORD`, `MAIL_AUTH`, `MAIL_STARTTLS`);
`APP_BASE_URL` (usada nos links dos e-mails, sem barra no final);
`SESSION_COOKIE_SECURE=true` (obrigatório em produção com HTTPS; em dev local fica false);
`MFA_ENCRYPTION_KEY` (**obrigatória**: 32 bytes em Base64, cifra os segredos do MFA; guarde em local seguro, se perder todos reconfiguram o MFA).
Gerar uma chave (PowerShell): `$b = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)`.
`MFA_ENFORCE_FOR_MANAGERS=false` só em desenvolvimento (o padrão é exigir MFA de administrador e gestor).

## Como o isolamento entre contas funciona
1. Toda tabela de negócio tem `account_id` e RLS forçado (`db/migration`).
2. A aplicação conecta com um papel sem privilégio de dono (`fleetflow_app`).
3. Todo acesso a dados passa por `AccountScope`, que grava o contexto da conta na transação.
4. Tabelas `auth_*` não têm RLS por desenho (ADR-016) e são usadas só pelo módulo `identity`.
5. `src/test/java/com/fleetflow/isolation` prova que a conta A não lê, edita nem apaga dados da B.

## Estrutura
- `accounts/` e `identity/`: módulos (API pública na raiz; `internal/` é privado)
- `shared/`: contexto da conta por transação, limite de tentativas, e-mail, segurança web
- `docs/adr/`: decisões de arquitetura

## Gestão de equipe (PR 4)
O administrador abre **Equipe** na tela inicial (`/app/usuarios`): cria operadores (usuário + senha provisória mostrada uma vez), desativa/reativa, gera nova senha para operador e redefine o MFA de quem perdeu o celular. Detalhes em `docs/adr/ADR-020-gestao-de-usuarios.md`.
