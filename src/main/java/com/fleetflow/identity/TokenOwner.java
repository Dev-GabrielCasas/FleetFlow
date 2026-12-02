package com.fleetflow.identity;

import java.util.UUID;

/** A quem pertence um token que acabou de ser consumido com sucesso. */
public record TokenOwner(UUID userId, UUID accountId) {}
