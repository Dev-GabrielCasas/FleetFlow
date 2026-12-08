package com.fleetflow.fleet;

import java.util.List;

/** Uma página de resultados (RF-12). {@code page} começa em 0. */
public record PageResult<T>(List<T> items, int page, int totalPages, long totalItems) {

  public boolean hasPrevious() {
    return page > 0;
  }

  public boolean hasNext() {
    return page + 1 < totalPages;
  }
}
