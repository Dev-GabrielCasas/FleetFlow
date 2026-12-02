package com.fleetflow.accounts.internal;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UnitRepository extends JpaRepository<Unit, UUID> {

  // Repare: não filtramos por account_id aqui. Quem filtra é o RLS, no banco.
  // O filtro na aplicação seria uma segunda defesa possível, mas a regra de ouro é que
  // um esquecimento de filtro NÃO pode vazar dados.
  List<Unit> findAllByOrderByNameAsc();
}
