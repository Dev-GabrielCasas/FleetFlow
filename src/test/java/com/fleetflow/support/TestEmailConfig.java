package com.fleetflow.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** Troca o envio real por SMTP pelo gravador de e-mails, em todos os testes de integração. */
@TestConfiguration(proxyBeanMethods = false)
public class TestEmailConfig {

  @Bean
  @Primary
  RecordingEmailSender recordingEmailSender() {
    return new RecordingEmailSender();
  }
}
