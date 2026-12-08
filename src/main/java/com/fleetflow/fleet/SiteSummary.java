package com.fleetflow.fleet;

import java.util.UUID;

/** Visão pública de uma obra. */
public record SiteSummary(UUID id, String name, boolean active) {}
