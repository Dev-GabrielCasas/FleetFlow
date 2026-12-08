package com.fleetflow.fleet;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Leitura do horímetro digitada pela pessoa: aceita "1234,5" e "1234.5". */
public final class HourMeter {

  private static final BigDecimal MAX = new BigDecimal("9999999.9");

  private HourMeter() {}

  /**
   * @return o valor com uma casa decimal
   * @throws FleetException se estiver vazio, não for número, for negativo ou absurdamente grande
   */
  public static BigDecimal parse(String text) {
    if (text == null || text.isBlank()) {
      throw new FleetException(FleetException.INVALID_HOUR_METER);
    }
    try {
      BigDecimal value =
          new BigDecimal(text.trim().replace(',', '.')).setScale(1, RoundingMode.HALF_UP);
      if (value.signum() < 0 || value.compareTo(MAX) > 0) {
        throw new FleetException(FleetException.INVALID_HOUR_METER);
      }
      return value;
    } catch (NumberFormatException e) {
      throw new FleetException(FleetException.INVALID_HOUR_METER);
    }
  }
}
