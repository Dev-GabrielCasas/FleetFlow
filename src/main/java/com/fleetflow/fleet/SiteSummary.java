package com.fleetflow.fleet;

import java.util.UUID;

/** Visão pública de uma obra. {@code active = false} significa obra concluída. */
public record SiteSummary(UUID id, String name, String client, String address, boolean active) {}
