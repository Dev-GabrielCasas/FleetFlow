# ADR-022 — Inventário alinhado aos requisitos (RF-10, RF-11, RF-12, RF-16)

**Status:** aceita (PR 6). Corrige o recorte do PR 5, que cobriu só parte dos requisitos.

## Decisões
- **Um cadastro só para máquinas, veículos e equipamentos.** O ativo tem tipo (inclui `CAMINHAO_CACAMBA`, `VEICULO_LEVE` e `EQUIPAMENTO`), marca, modelo, ano, placa, número de série, unidade de medida (`HOURS` ou `KM`), leitura atual e situação. Veículos usam km; máquinas, horas.
- **Placa:** gravada sem hífen e em maiúsculas (7 letras/números: serve para o formato antigo e o Mercosul). Única por conta quando informada. O número de série **não** é único (informativo; entra na ficha de revisão).
- **Situação** (`AVAILABLE`, `IN_OPERATION`, `IN_MAINTENANCE`): hoje todo ativo nasce disponível. Quem a altera são os próximos módulos: abrir/concluir manutenção (RF-24) e apontamento. Não há tela para editá-la à mão, de propósito: ela é consequência, não cadastro.
- **Leitura nunca diminui (RF-16):** o serviço compara dentro da transação e o banco tem um gatilho (`equipment_meter_never_decreases`) como rede de segurança. Consequência assumida: erro de digitação para MAIOR não tem correção pela tela. Quando houver auditoria, um "ajuste de leitura" com justificativa pode ser o caminho.
- **Coluna renomeada** `hour_meter` -> `meter_reading` (serve a horas e km). Como o PR 5 ainda era recente, preferimos corrigir o nome agora a carregar um nome enganoso.
- **Obra:** ganhou cliente e endereço (texto livre, opcionais). "Concluída" é `active = false` (a obra deixa de aparecer para lançar produção e pode ser reaberta).
- **Busca, filtro e paginação (RF-12):** texto livre (identificação, marca, modelo, placa, série; nome, cliente, endereço), filtro por situação e páginas de 20. Ativos primeiro, depois por nome. `%` e `_` digitados são descartados para não virarem curinga.
- **Parâmetros do formulário** chegam por um `record` (binding por construtor) e viram `EquipmentData`/`SiteData` no serviço, que valida e normaliza tudo.

## Fora deste PR
- Histórico/ficha de manutenção do ativo (PR 7 e 8).
- Troca da unidade de medida de um ativo que já tem histórico (hoje é permitida, é só cadastro).
- Importação em lote (planilha) e foto do ativo.
