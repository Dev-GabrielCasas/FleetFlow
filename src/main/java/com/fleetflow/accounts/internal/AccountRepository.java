package com.fleetflow.accounts.internal;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Repositório interno. Nunca é chamado fora de um AccountScope (senão o RLS devolve vazio). */
public interface AccountRepository extends JpaRepository<Account, UUID> {}
