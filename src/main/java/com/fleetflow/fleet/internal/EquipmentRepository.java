package com.fleetflow.fleet.internal;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Só use dentro de um AccountScope. Fora dele o RLS devolve vazio. */
public interface EquipmentRepository extends JpaRepository<Equipment, UUID> {

  long countByActiveTrue();

  List<Equipment> findAllByActiveTrueOrderByCodeAsc();
}
