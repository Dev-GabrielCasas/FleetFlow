package com.fleetflow.identity;

/** Linha da lista de usuários do administrador: o usuário e se ele usa verificação em 2 etapas. */
public record ManagedUser(UserSummary user, boolean mfaEnabled) {}
