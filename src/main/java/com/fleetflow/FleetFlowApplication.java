package com.fleetflow;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Ponto de entrada. Todos os módulos (accounts, catalog...) ficam em subpacotes deste. */
@SpringBootApplication
public class FleetFlowApplication {

  public static void main(String[] args) {
    SpringApplication.run(FleetFlowApplication.class, args);
  }
}
