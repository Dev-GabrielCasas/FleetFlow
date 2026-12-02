package com.fleetflow.accounts;

/** O slug da empresa já está em uso. (Será mapeado para problem details na camada web.) */
public class SlugAlreadyTakenException extends RuntimeException {

  public SlugAlreadyTakenException(String slug) {
    super("Slug já em uso: " + slug);
  }
}
