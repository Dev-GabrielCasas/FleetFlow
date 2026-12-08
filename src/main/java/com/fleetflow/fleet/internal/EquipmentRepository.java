package com.fleetflow.fleet.internal;

import com.fleetflow.fleet.EquipmentStatus;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Só use dentro de um AccountScope. Fora dele o RLS devolve vazio. */
public interface EquipmentRepository extends JpaRepository<Equipment, UUID> {

  long countByActiveTrue();

  List<Equipment> findAllByActiveTrueOrderByCodeAsc();

  /** {@code pattern} já vem em minúsculas e com % nas pontas (sem % ou _ do usuário). */
  @Query(
      "select e from Equipment e where e.status in :statuses and e.unitId in :unitIds and ("
          + "lower(e.code) like :pattern or lower(coalesce(e.brand, '')) like :pattern "
          + "or lower(coalesce(e.model, '')) like :pattern or lower(coalesce(e.plate, '')) like :pattern "
          + "or lower(coalesce(e.serialNumber, '')) like :pattern)")
  Page<Equipment> search(
      @Param("pattern") String pattern,
      @Param("statuses") Collection<EquipmentStatus> statuses,
      @Param("unitIds") Collection<UUID> unitIds,
      Pageable pageable);
}
