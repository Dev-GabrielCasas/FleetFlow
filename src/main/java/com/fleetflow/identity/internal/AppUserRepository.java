package com.fleetflow.identity.internal;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Só use dentro de um AccountScope. Fora dele o RLS devolve vazio. */
public interface AppUserRepository extends JpaRepository<AppUser, UUID> {}
