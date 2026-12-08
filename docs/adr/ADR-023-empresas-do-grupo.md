# ADR-023 — Empresas do grupo (unidades/CNPJs)

**Status:** aceita (PR 7). Cobre RF-09 e prepara a ordem de serviço (PR 8).

## Contexto
Um mesmo cliente tem várias empresas no grupo (ex.: Irineu Imóveis e GF), e cada máquina pertence a uma delas. O modelo já tinha `account` (o grupo) e `unit` (a empresa/CNPJ), e o equipamento já guardava `unit_id`. O PR 6 usava sempre a primeira unidade; faltava a tela e a escolha da dona.

## Decisões
- **"Empresa" na tela = `unit` no banco.** Sem tabela nova: só a migração V8 (nome único por conta, ignorando maiúsculas; CNPJ de 14 dígitos único por conta quando informado).
- **CNPJ opcional, mas validado** (dígitos verificadores) quando digitado; aceita pontuação e é gravado só com dígitos.
- **Quem faz o quê:** criar e editar empresas exige `ACCOUNT_SETTINGS` (administrador). Quem gerencia a frota (gestor) apenas **lista** as empresas, para escolher a dona de cada ativo.
- **Onde mora o código:** o serviço de empresas está no módulo `fleet` (`CompanyService`), que checa a permissão e delega ao `AccountService` (accounts), que continua sem conhecer usuários. Pôr a checagem em accounts criaria dependência circular com identity.
- **Dona do ativo:** `EquipmentData.unitId`. Sem informar, usa a primeira empresa por nome (compatibilidade com o PR 6). Empresa de outra conta é recusada **antes** de gravar (as chaves estrangeiras do Postgres não respeitam o RLS, então a conferência explícita evita vazar a existência do id). Trocar a dona na edição é permitido.
- **Listagem:** filtro por empresa e nome da empresa em cada linha, mostrados só quando a conta tem mais de uma.
- **Sem desativar empresa** neste PR: ainda não há necessidade, e um ativo precisa sempre de uma dona.

## Fora deste PR
- Obras por empresa (hoje a obra é da conta toda).
- Dados cadastrais completos da empresa (endereço, logo para a ordem de serviço impressa).
- Limite de equipamentos por empresa (RF-08 continua por conta).

## Riscos conhecidos
- A conta nasce com uma empresa chamada "Matriz"; o administrador deve renomeá-la (ex.: "Irineu Imóveis"). Poderíamos usar o nome da empresa informado no cadastro; fica como melhoria.
