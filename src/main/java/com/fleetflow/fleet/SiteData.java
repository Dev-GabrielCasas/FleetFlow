package com.fleetflow.fleet;

/** Dados de cadastro de uma obra (entrada do FleetService). Cliente e endereço são opcionais. */
public record SiteData(String name, String client, String address) {}
