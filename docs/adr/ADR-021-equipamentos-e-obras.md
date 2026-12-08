# ADR-021 — Equipamentos e obras

**Status:** aceita (PR 5). Cobre RF-10, RF-11 e RF-08.

## Decisões
- **Módulo `fleet`** com porta pública `FleetService`; entidades e repositórios em `fleet.internal`. Outros módulos (apontamento, manutenção) só enxergam `EquipmentSummary` e `SiteSummary`.
- **Quem faz o quê:** cadastrar, editar e desativar exige `FLEET_MANAGE` (administrador e gestor). O operador só lista os itens **ativos** (`requireAnyPermission(FLEET_MANAGE, PRODUCTION_LOG_CREATE)`), para escolher a máquina e a obra ao lançar a produção.
- **Identificação da máquina:** texto livre curto, do jeito que o operador fala ("D4 01"). Único por empresa **sem diferenciar maiúsculas** (índice único em `lower(code)`); espaços repetidos são colapsados. O índice do banco é quem decide duplicidade, então vale mesmo sob concorrência.
- **Obra:** só o nome (único por empresa, sem diferenciar maiúsculas). Cliente, endereço e responsável entram quando houver necessidade real.
- **Horímetro:** `hour_meter` é a leitura ATUAL da máquina (uma casa decimal; aceita vírgula ou ponto). Os apontamentos (próximo PR) partem dela e a atualizam; a diferença entre final e inicial dá as horas trabalhadas, que alimentam a manutenção preventiva. Editar o valor na tela é permitido agora (correção de digitação); quando houver apontamentos, a correção deve ser auditada.
- **Desativar, não apagar:** equipamentos e obras antigos continuam referenciados pelo histórico. Os desativados somem da lista de lançamento.
- **Limite do plano (RF-08):** `account.max_equipment` conta só equipamentos ATIVOS, ao criar e ao reativar. Limite comercial, não de segurança: dois cadastros simultâneos podem passar do limite por 1 e isso foi aceito para não travar a tabela.
- **Unidade (ADR-003):** o equipamento guarda `unit_id` com FK composta `(account_id, unit_id)`, então não aponta para unidade de outra empresa. No MVP toda conta tem uma unidade e o equipamento usa essa. A obra não pertence a uma unidade.
- **RLS** nas duas tabelas (`FORCE`, política por `account_id`); `GRANT` sem DELETE. O teste guardião de RLS cobre as tabelas novas automaticamente.

## Fora deste PR
- Caminhões medidos em km (odômetro) em vez de horas; placa, ano, número de série.
- Importação em lote (planilha) e foto da máquina.
- Vínculo de máquina fixa a operador.

## Riscos conhecidos
- Mudar o tipo de um equipamento já usado é permitido; se um dia o tipo afetar cálculos, passa a exigir regra própria.
- Sem log de auditoria de quem editou o horímetro (entra com o módulo de auditoria).
