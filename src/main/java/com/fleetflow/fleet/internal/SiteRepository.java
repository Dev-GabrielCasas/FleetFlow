package com.fleetflow.fleet.internal;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Só use dentro de um AccountScope. Fora dele o RLS devolve vazio. */
public interface SiteRepository extends JpaRepository<Site, UUID> {

  List<Site> findAllByActiveTrueOrderByNameAsc();
}
