package com.fleetflow.identity.internal;

import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Só use dentro de um AccountScope (a tabela tem RLS). */
public interface MfaRecoveryCodeRepository extends JpaRepository<MfaRecoveryCode, UUID> {

  /** Marca o código como usado, de forma atômica. Devolve 1 se existia e estava livre. */
  @Modifying
  @Query(
      "update MfaRecoveryCode c set c.usedAt = :now "
          + "where c.userId = :userId and c.codeHash = :hash and c.usedAt is null")
  int consume(
      @Param("userId") UUID userId, @Param("hash") String hash, @Param("now") Instant now);

  @Modifying
  @Query("delete from MfaRecoveryCode c where c.userId = :userId")
  int deleteAllOf(@Param("userId") UUID userId);

  @Query("select count(c) from MfaRecoveryCode c where c.userId = :userId and c.usedAt is null")
  long countUnused(@Param("userId") UUID userId);
}
