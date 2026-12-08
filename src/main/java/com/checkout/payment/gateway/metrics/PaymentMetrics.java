package com.checkout.payment.gateway.metrics;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;

/** Records payment execution durations with bounded stage and outcome labels. */
@Component
public class PaymentMetrics {
  private final MeterRegistry registry;

  /**
   * Uses the application's registry for elapsed-time measurement and publication.
   *
   * @param registry Micrometer registry receiving the timers
   */
  public PaymentMetrics(MeterRegistry registry) {
    this.registry = registry;
  }

  /**
   * Times an action, including failed executions, without changing its result or exception.
   *
   * @param <T> action result type
   * @param stage fixed stage label; never use request identifiers or card details
   * @param action operation to execute once
   * @return the action's result
   */
  public <T> T record(String stage, Supplier<T> action) {
    Timer.Sample sample = Timer.start(registry);
    String outcome = "error";
    try {
      T result = action.get();
      outcome = "success";
      return result;
    } finally {
      sample.stop(Timer.builder("payment.gateway.duration")
          .description("Payment execution time by stage, including failed executions")
          .tags("stage", stage, "outcome", outcome)
          .register(registry));
    }
  }
}
