# ADR-012: Flyway (SQL) + Spring Data JPA, papéis separados no banco
Status: aceita.
Decisão: migrations em SQL puro executadas por `fleetflow_owner`; a aplicação conecta como `fleetflow_app` (sem privilégio de dono, sem BYPASSRLS). Tabelas com `ENABLE` + `FORCE ROW LEVEL SECURITY`. Contexto da conta via `set_config('app.account_id', ..., true)` no início de cada transação (`AccountScope`).
Consequência: o RLS vale de verdade para a aplicação; toda tabela nova precisa de policy e GRANT explícitos (guardado por teste).
