package com.fleetflow.fleet.internal;

import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Só use dentro de um AccountScope. Fora dele o RLS devolve vazio. */
public interface SiteRepository extends JpaRepository<Site, UUID> {

  List<Site> findAllByActiveTrueOrderByNameAsc();

  @Query(
      "select s from Site s where lower(s.name) like :pattern "
          + "or lower(coalesce(s.client, '')) like :pattern "
          + "or lower(coalesce(s.address, '')) like :pattern")
  Page<Site> search(@Param("pattern") String pattern, Pageable pageable);
}
