package com.fleetflow.identity.internal.web;

/**
 * Dados do formulário de cadastro. É um JavaBean (getters/setters) porque o Thymeleaf liga os
 * campos por propriedade. A validação de verdade fica no RegistrationService.
 */
public class RegistrationForm {

  private String companyName;
  private String adminName;
  private String email;
  private String password;
  private String passwordConfirm;
  private boolean acceptTerms;

  public String getCompanyName() {
    return companyName;
  }

  public void setCompanyName(String companyName) {
    this.companyName = companyName;
  }

  public String getAdminName() {
    return adminName;
  }

  public void setAdminName(String adminName) {
    this.adminName = adminName;
  }

  public String getEmail() {
    return email;
  }

  public void setEmail(String email) {
    this.email = email;
  }

  public String getPassword() {
    return password;
  }

  public void setPassword(String password) {
    this.password = password;
  }

  public String getPasswordConfirm() {
    return passwordConfirm;
  }

  public void setPasswordConfirm(String passwordConfirm) {
    this.passwordConfirm = passwordConfirm;
  }

  public boolean isAcceptTerms() {
    return acceptTerms;
  }

  public void setAcceptTerms(boolean acceptTerms) {
    this.acceptTerms = acceptTerms;
  }
}
