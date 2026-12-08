package com.fleetflow.shared;

import static org.assertj.core.api.Assertions.assertThat;

import com.fleetflow.shared.ratelimit.RateLimiter;
import com.fleetflow.support.PostgresIntegrationTest;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class RateLimiterTest extends PostgresIntegrationTest {

  @Autowired RateLimiter limiter;

  private static String bucket() {
    return "test:" + UUID.randomUUID();
  }

  @Test
  @DisplayName("permite até o limite e bloqueia a partir daí")
  void blocksAfterTheLimit() {
    String bucket = bucket();
    Duration window = Duration.ofMinutes(15);

    assertThat(limiter.tryAcquire(bucket, 3, window)).isTrue();
    assertThat(limiter.tryAcquire(bucket, 3, window)).isTrue();
    assertThat(limiter.tryAcquire(bucket, 3, window)).isTrue();
    assertThat(limiter.tryAcquire(bucket, 3, window)).isFalse();
    assertThat(limiter.tryAcquire(bucket, 3, window)).isFalse();
  }

  @Test
  @DisplayName("chaves diferentes têm contadores independentes")
  void bucketsAreIndependent() {
    String a = bucket();
    String b = bucket();
    Duration window = Duration.ofMinutes(15);

    assertThat(limiter.tryAcquire(a, 1, window)).isTrue();
    assertThat(limiter.tryAcquire(a, 1, window)).isFalse();
    assertThat(limiter.tryAcquire(b, 1, window)).isTrue();
  }

  @Test
  @DisplayName("reset libera de novo (ex.: depois de login com sucesso)")
  void resetClearsTheCounter() {
    String bucket = bucket();
    Duration window = Duration.ofMinutes(15);
    limiter.tryAcquire(bucket, 1, window);
    assertThat(limiter.tryAcquire(bucket, 1, window)).isFalse();

    limiter.reset(bucket);

    assertThat(limiter.tryAcquire(bucket, 1, window)).isTrue();
  }

  @Test
  @DisplayName("a janela expira e o contador recomeça")
  void windowExpires() throws InterruptedException {
    String bucket = bucket();
    Duration window = Duration.ofSeconds(1);
    assertThat(limiter.tryAcquire(bucket, 1, window)).isTrue();
    assertThat(limiter.tryAcquire(bucket, 1, window)).isFalse();

    Thread.sleep(1_300);

    assertThat(limiter.tryAcquire(bucket, 1, window)).isTrue();
  }

  @Test
  @DisplayName("isBlocked só consulta; quem conta é recordFailure")
  void blockedOnlyAfterRecordedFailures() {
    String bucket = bucket();
    Duration window = Duration.ofMinutes(15);

    assertThat(limiter.isBlocked(bucket, 2, window)).isFalse();
    assertThat(limiter.isBlocked(bucket, 2, window)).as("consultar não conta").isFalse();

    limiter.recordFailure(bucket, window);
    assertThat(limiter.isBlocked(bucket, 2, window)).isFalse();
    limiter.recordFailure(bucket, window);
    assertThat(limiter.isBlocked(bucket, 2, window)).isTrue();

    limiter.reset(bucket);
    assertThat(limiter.isBlocked(bucket, 2, window)).isFalse();
  }
}
