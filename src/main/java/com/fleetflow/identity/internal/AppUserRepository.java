package com.fleetflow.identity.internal;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Só use dentro de um AccountScope. Fora dele o RLS devolve vazio. */
public interface AppUserRepository extends JpaRepository<AppUser, UUID> {

  /**
   * Avança o "último intervalo TOTP usado" de forma ATÔMICA, só se o novo for maior. Devolve 1 se
   * avançou, 0 se esse código (ou um mais novo) já foi usado. É isso que impede que dois pedidos
   * simultâneos reaproveitem o mesmo código.
   */
  @Modifying
  @Query(
      "update AppUser u set u.mfaLastStep = :step "
          + "where u.id = :id and (u.mfaLastStep is null or u.mfaLastStep < :step)")
  int advanceMfaStep(@Param("id") UUID id, @Param("step") long step);
}
