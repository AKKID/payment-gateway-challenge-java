package com.checkout.payment.gateway.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.checkout.payment.gateway.enums.PaymentStatus;
import com.checkout.payment.gateway.exception.EventProcessingException;
import com.checkout.payment.gateway.exception.InvalidPaymentRequestException;
import com.checkout.payment.gateway.metrics.PaymentMetrics;
import com.checkout.payment.gateway.model.FieldValidationError;
import com.checkout.payment.gateway.model.PostPaymentRequest;
import com.checkout.payment.gateway.model.PostPaymentResponse;
import com.checkout.payment.gateway.repository.PaymentsRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PaymentGatewayServiceTest {
  private final PaymentsRepository repository = mock(PaymentsRepository.class);
  private final BankClient bank = mock(BankClient.class);
  private final PaymentRequestValidator validator = mock(PaymentRequestValidator.class);
  private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
  private final PaymentGatewayService service =
      new PaymentGatewayService(repository, validator, bank, new PaymentMetrics(registry),
          new IdempotencyService());
  private final PostPaymentRequest request =
      new PostPaymentRequest("12345678900001", 12, 2099, "USD", 100, "001");

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void test_bankDecision_maskedPaymentStored(boolean authorized) {
    // Given
    when(bank.authorize(request)).thenReturn(authorized);
    // When
    PostPaymentResponse result = service.processPayment(request, UUID.randomUUID().toString());
    // Then
    assertNotNull(result.getId());
    assertEquals(authorized ? PaymentStatus.AUTHORIZED : PaymentStatus.DECLINED, result.getStatus());
    assertEquals("0001", result.getCardNumberLastFour());
    assertEquals(12, result.getExpiryMonth());
    assertEquals(2099, result.getExpiryYear());
    assertEquals("USD", result.getCurrency());
    assertEquals(100, result.getAmount());
    verify(repository).add(result);
    assertEquals(1, registry.get("payment.gateway.duration")
        .tags("stage", "bank", "outcome", "success").timer().count());
  }

  @Test
  void test_invalidRequest_bankAndRepositoryNotCalled() {
    // Given
    PostPaymentRequest invalid = null;
    doThrow(new InvalidPaymentRequestException(
        List.of(new FieldValidationError(
            "request", "is required")))).when(validator).validate(invalid);
    // When
    assertThrows(InvalidPaymentRequestException.class,
        () -> service.processPayment(invalid, UUID.randomUUID().toString()));
    // Then
    verifyNoInteractions(bank, repository);
  }

  @Test
  void test_bankFailure_paymentNotStored() {
    // Given
    when(bank.authorize(request)).thenThrow(new RuntimeException("Unavailable"));
    // When
    assertThrows(RuntimeException.class, () -> service.processPayment(request, UUID.randomUUID().toString()));
    // Then
    verifyNoInteractions(repository);
    assertEquals(1, registry.get("payment.gateway.duration")
        .tags("stage", "bank", "outcome", "error").timer().count());
  }

  @Test
  void test_existingPayment_returned() {
    // Given
    PostPaymentResponse payment = new PostPaymentResponse();
    UUID id = UUID.randomUUID();
    when(repository.get(id)).thenReturn(Optional.of(payment));
    // When
    PostPaymentResponse result = service.getPaymentById(id);
    // Then
    assertSame(payment, result);
  }

  @Test
  void test_unknownPayment_notFound() {
    // Given
    UUID id = UUID.randomUUID();
    when(repository.get(id)).thenReturn(Optional.empty());
    // When
    EventProcessingException error = assertThrows(EventProcessingException.class, () -> service.getPaymentById(id));
    // Then
    assertEquals("Payment not found", error.getMessage());
  }

  @Test
  void test_storageFailure_propagated() {
    // Given
    when(bank.authorize(request)).thenReturn(true);
    doThrow(new IllegalStateException("Storage unavailable")).when(repository)
        .add(any(PostPaymentResponse.class));
    // When
    assertThrows(IllegalStateException.class, () -> service.processPayment(request, UUID.randomUUID().toString()));
    // Then
    verify(bank).authorize(request);
    verify(repository).add(any(PostPaymentResponse.class));
  }

  @Test
  void test_missingIdempotencyKey_paymentProcessedNormally() {
    // Given
    when(bank.authorize(request)).thenReturn(true);
    // When
    PostPaymentResponse payment = service.processPayment(request, null);
    // Then
    assertEquals(PaymentStatus.AUTHORIZED, payment.getStatus());
    verify(repository).add(payment);
    verify(bank).authorize(request);
  }
}
