package com.checkout.payment.gateway.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.checkout.payment.gateway.enums.PaymentStatus;
import com.checkout.payment.gateway.exception.IdempotencyConflictException;
import com.checkout.payment.gateway.exception.InvalidPaymentRequestException;
import com.checkout.payment.gateway.model.PostPaymentRequest;
import com.checkout.payment.gateway.model.PostPaymentResponse;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class IdempotencyServiceTest {
  private final IdempotencyService service = new IdempotencyService();
  private final PostPaymentRequest request =
      new PostPaymentRequest("12345678900001", 12, 2099, "USD", 100, "001");

  @ParameterizedTest
  @ValueSource(strings = {"AUTHORIZED", "DECLINED"})
  void test_completedDuplicate_originalResponseReplayedWithoutExecution(String status) {
    // Given
    PostPaymentResponse payment = new PostPaymentResponse();
    payment.setStatus(PaymentStatus.valueOf(status));
    AtomicInteger executions = new AtomicInteger();
    Supplier<PostPaymentResponse> action = () -> {
      executions.incrementAndGet();
      return payment;
    };
    // When
    PostPaymentResponse first = service.execute("same-key", request, action);
    PostPaymentResponse replay = service.execute("same-key",
        new PostPaymentRequest("12345678900001", 12, 2099, "USD", 100, "001"), action);
    // Then
    assertSame(payment, first);
    assertSame(first, replay);
    assertEquals(1, executions.get());
  }

  static Stream<PostPaymentRequest> changedRequests() {
    return Stream.of(
        new PostPaymentRequest("12345678900002", 12, 2099, "USD", 100, "001"),
        new PostPaymentRequest("12345678900001", 11, 2099, "USD", 100, "001"),
        new PostPaymentRequest("12345678900001", 12, 2098, "USD", 100, "001"),
        new PostPaymentRequest("12345678900001", 12, 2099, "EUR", 100, "001"),
        new PostPaymentRequest("12345678900001", 12, 2099, "USD", 101, "001"),
        new PostPaymentRequest("12345678900001", 12, 2099, "USD", 100, "002"));
  }

  @ParameterizedTest
  @MethodSource("changedRequests")
  void test_sameKeyDifferentField_conflictWithoutExecution(PostPaymentRequest changed) {
    // Given
    service.execute("same-key", request, PostPaymentResponse::new);
    AtomicInteger executions = new AtomicInteger();
    // When
    IdempotencyConflictException error = assertThrows(IdempotencyConflictException.class,
        () -> service.execute("same-key", changed, () -> {
          executions.incrementAndGet();
          return new PostPaymentResponse();
        }));
    // Then
    assertEquals("Idempotency key was used with a different request", error.getMessage());
    assertEquals(0, executions.get());
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {" ", "has space", "invalid!", "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789abc"})
  void test_invalidKey_rejectedWithoutExecution(String key) {
    // Given
    AtomicInteger executions = new AtomicInteger();
    // When
    InvalidPaymentRequestException error = assertThrows(InvalidPaymentRequestException.class,
        () -> service.execute(key, request, () -> {
          executions.incrementAndGet();
          return new PostPaymentResponse();
        }));
    // Then
    assertEquals("Idempotency-Key", error.getErrors().get(0).field());
    assertEquals(0, executions.get());
  }

  @Test
  void test_differentKeys_independentExecutions() {
    // Given
    AtomicInteger executions = new AtomicInteger();
    Supplier<PostPaymentResponse> action = () -> {
      executions.incrementAndGet();
      return new PostPaymentResponse();
    };
    // When
    service.execute("key-one", request, action);
    service.execute("key-two", request, action);
    // Then
    assertEquals(2, executions.get());
  }

  @Test
  void test_executionFailure_keyReleasedAndOriginalErrorPropagated() {
    // Given
    IllegalStateException failure = new IllegalStateException("Storage failure");
    AtomicInteger executions = new AtomicInteger();
    PostPaymentResponse payment = new PostPaymentResponse();
    Supplier<PostPaymentResponse> action = () -> {
      if (executions.incrementAndGet() == 1) {
        throw failure;
      }
      return payment;
    };
    // When
    IllegalStateException first = assertThrows(IllegalStateException.class,
        () -> service.execute("retry-key", request, action));
    PostPaymentResponse retry = service.execute("retry-key", request, action);
    PostPaymentResponse replay = service.execute("retry-key", request, action);
    // Then
    assertSame(failure, first);
    assertSame(payment, retry);
    assertSame(retry, replay);
    assertEquals(2, executions.get());
  }

  @Test
  void test_concurrentDuplicate_conflictAndOnlyOneExecution() throws Exception {
    // Given
    ExecutorService executor = Executors.newSingleThreadExecutor();
    CountDownLatch started = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    AtomicInteger executions = new AtomicInteger();
    PostPaymentResponse payment = new PostPaymentResponse();
    Supplier<PostPaymentResponse> action = () -> {
      executions.incrementAndGet();
      started.countDown();
      try {
        if (!release.await(5, TimeUnit.SECONDS)) {
          throw new IllegalStateException("Test action was not released");
        }
      } catch (InterruptedException ex) {
        Thread.currentThread().interrupt();
        throw new IllegalStateException(ex);
      }
      return payment;
    };
    try {
      // When
      Future<PostPaymentResponse> first = executor.submit(
          () -> service.execute("concurrent-key", request, action));
      assertTrue(started.await(5, TimeUnit.SECONDS));
      IdempotencyConflictException duplicate = assertThrows(IdempotencyConflictException.class,
          () -> service.execute("concurrent-key", request, action));
      PostPaymentResponse independent = service.execute("other-key", request, PostPaymentResponse::new);
      release.countDown();
      PostPaymentResponse completed = first.get(5, TimeUnit.SECONDS);
      PostPaymentResponse replay = service.execute("concurrent-key", request, action);
      // Then
      assertEquals("Payment is still processing", duplicate.getMessage());
      assertNotNull(independent);
      assertSame(payment, completed);
      assertSame(completed, replay);
      assertEquals(1, executions.get());
    } finally {
      release.countDown();
      executor.shutdownNow();
    }
  }
  @Test
  void test_bankUnavailable_sameKeyCanRetryAndThenReplay() {
    // Given
    ResponseStatusException failure =
        new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Bank unavailable");
    AtomicInteger executions = new AtomicInteger();
    PostPaymentResponse payment = new PostPaymentResponse();
    Supplier<PostPaymentResponse> action = () -> {
      if (executions.incrementAndGet() == 1) {
        throw failure;
      }
      return payment;
    };
    // When
    ResponseStatusException first = assertThrows(ResponseStatusException.class,
        () -> service.execute("retry-key", request, action));
    PostPaymentResponse recovered = service.execute("retry-key", request, action);
    PostPaymentResponse replay = service.execute("retry-key", request, action);
    // Then
    assertSame(failure, first);
    assertSame(payment, recovered);
    assertSame(recovered, replay);
    assertEquals(2, executions.get());
  }

  @Test
  void test_persistentBankFailure_eachSubmissionCanAttemptAgain() {
    // Given
    AtomicInteger executions = new AtomicInteger();
    Supplier<PostPaymentResponse> action = () -> {
      executions.incrementAndGet();
      throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Bank unavailable");
    };
    // When
    assertThrows(ResponseStatusException.class, () -> service.execute("retry-key", request, action));
    assertThrows(ResponseStatusException.class, () -> service.execute("retry-key", request, action));
    // Then
    assertEquals(2, executions.get());
  }

  @Test
  void test_non503Failure_keyReleasedForRetry() {
    // Given
    AtomicInteger executions = new AtomicInteger();
    Supplier<PostPaymentResponse> action = () -> {
      executions.incrementAndGet();
      throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Storage failure");
    };
    // When
    ResponseStatusException first = assertThrows(ResponseStatusException.class,
        () -> service.execute("storage-key", request, action));
    ResponseStatusException retry = assertThrows(ResponseStatusException.class,
        () -> service.execute("storage-key", request, action));
    // Then
    assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, first.getStatusCode());
    assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, retry.getStatusCode());
    assertEquals(2, executions.get());
  }

}
