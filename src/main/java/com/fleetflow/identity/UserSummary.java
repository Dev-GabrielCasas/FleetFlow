package com.fleetflow.identity;

import java.util.UUID;

/** Visão pública de um usuário. Nunca carrega o hash da senha. */
public record UserSummary(
    UUID id,
    UUID accountId,
    Role role,
    String email,
    String username,
    String fullName,
    boolean active,
    boolean emailVerified,
    boolean mustChangePassword) {}
