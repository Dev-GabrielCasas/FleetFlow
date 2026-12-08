package com.fleetflow.fleet;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Leitura de horímetro ou odômetro digitada pela pessoa: aceita "1234,5" e "1234.5". */
public final class MeterReading {

  private static final BigDecimal MAX = new BigDecimal("9999999.9");

  private MeterReading() {}

  /**
   * @return o valor com uma casa decimal
   * @throws FleetException se estiver vazio, não for número, for negativo ou absurdamente grande
   */
  public static BigDecimal parse(String text) {
    if (text == null || text.isBlank()) {
      throw new FleetException(FleetException.INVALID_METER);
    }
    BigDecimal value;
    try {
      value = new BigDecimal(text.trim().replace(',', '.')).setScale(1, RoundingMode.HALF_UP);
    } catch (NumberFormatException e) {
      throw new FleetException(FleetException.INVALID_METER);
    }
    if (value.signum() < 0 || value.compareTo(MAX) > 0) {
      throw new FleetException(FleetException.INVALID_METER);
    }
    return value;
  }
}
