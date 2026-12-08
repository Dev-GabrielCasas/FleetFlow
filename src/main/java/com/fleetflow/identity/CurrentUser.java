package com.fleetflow.identity;

import java.util.UUID;

/**
 * Quem está logado nesta requisição. É o ÚNICO jeito de um serviço saber o accountId: ele vem da
 * sessão autenticada, nunca de um parâmetro da requisição (parâmetro o cliente pode forjar).
 */
public record CurrentUser(UUID userId, UUID accountId, Role role) {}
