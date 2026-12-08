package com.checkout.payment.gateway.metrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.micrometer.core.instrument.MockClock;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleConfig;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

class PaymentMetricsTest {
  private final MockClock clock = new MockClock();
  private final SimpleMeterRegistry registry = new SimpleMeterRegistry(SimpleConfig.DEFAULT, clock);
  private final PaymentMetrics metrics = new PaymentMetrics(registry);

  @Test
  void test_successfulStage_durationAndResultRecorded() {
    // Given
    Supplier<String> action = () -> {
      clock.add(Duration.ofMillis(125));
      return "result";
    };
    // When
    String result = metrics.record("bank", action);
    // Then
    Timer timer = registry.get("payment.gateway.duration")
        .tags("stage", "bank", "outcome", "success").timer();
    assertEquals("result", result);
    assertEquals(1, timer.count());
    assertEquals(125, timer.totalTime(TimeUnit.MILLISECONDS));
    assertEquals(125, timer.max(TimeUnit.MILLISECONDS));
  }

  @Test
  void test_failedStage_durationRecordedAndOriginalExceptionRethrown() {
    // Given
    RuntimeException failure = new RuntimeException("Unavailable");
    Supplier<String> action = () -> {
      clock.add(Duration.ofMillis(250));
      throw failure;
    };
    // When
    RuntimeException error = assertThrows(RuntimeException.class, () -> metrics.record("bank", action));
    // Then
    assertSame(failure, error);
    Timer timer = registry.get("payment.gateway.duration")
        .tags("stage", "bank", "outcome", "error").timer();
    assertEquals(1, timer.count());
    assertEquals(250, timer.totalTime(TimeUnit.MILLISECONDS));
  }

  @Test
  void test_repeatedStage_countsAndDurationsAggregated() {
    // Given
    Supplier<Boolean> action = () -> {
      clock.add(Duration.ofMillis(10));
      return true;
    };
    // When
    metrics.record("bank", action);
    metrics.record("bank", action);
    // Then
    Timer timer = registry.get("payment.gateway.duration")
        .tags("stage", "bank", "outcome", "success").timer();
    assertEquals(2, timer.count());
    assertEquals(20, timer.totalTime(TimeUnit.MILLISECONDS));
  }
}
