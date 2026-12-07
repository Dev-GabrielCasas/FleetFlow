package com.fleetflow.identity;

import java.util.List;

/** O cadastro tem campos inválidos. Carrega todos os problemas de uma vez, para a tela mostrá-los juntos. */
public class RegistrationValidationException extends RuntimeException {

  /**
   * @param field nome do campo do formulário
   * @param code chave em messages.properties (se não existir, vale {@code message})
   * @param message texto padrão em português, seguro para exibir
   */
  public record FieldProblem(String field, String code, String message) {}

  private final List<FieldProblem> problems;

  public RegistrationValidationException(List<FieldProblem> problems) {
    super("Dados de cadastro inválidos");
    this.problems = List.copyOf(problems);
  }

  public List<FieldProblem> problems() {
    return problems;
  }
}
