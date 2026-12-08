package com.checkout.payment.gateway.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.checkout.payment.gateway.enums.PaymentStatus;
import com.checkout.payment.gateway.model.ErrorResponse;
import com.checkout.payment.gateway.model.FieldValidationError;
import com.checkout.payment.gateway.model.RejectedPaymentResponse;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;

class CommonExceptionHandlerTest {
  private final CommonExceptionHandler handler = new CommonExceptionHandler();

  @Test
  void test_invalidRequest_rejectedWithoutSensitiveMessage() {
    // Given
    IllegalArgumentException error = new IllegalArgumentException("sensitive");
    // When
    ResponseEntity<RejectedPaymentResponse> response = handler.handleBadRequest(error);
    // Then
    assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
    assertEquals(PaymentStatus.REJECTED, response.getBody().status());
    assertEquals("Invalid payment request", response.getBody().message());
    assertEquals("request", response.getBody().errors().get(0).field());
    assertFalse(response.getBody().toString().contains("sensitive"));
  }

  @Test
  void test_missingPayment_notFound() {
    // Given
    EventProcessingException error = new EventProcessingException("Payment not found");
    // When
    ResponseEntity<ErrorResponse> response = handler.handleException(error);
    // Then
    assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
    assertEquals("Payment not found", response.getBody().getMessage());
  }

  @Test
  void test_bankFailure_serviceUnavailable() {
    // Given
    ResponseStatusException error = new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Bank unavailable");
    // When
    ResponseEntity<ErrorResponse> response = handler.handleBankFailure(error);
    // Then
    assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
    assertEquals("Bank unavailable", response.getBody().getMessage());
  }
  @Test
  void test_paymentValidationFailure_fieldDetailsReturned() {
    // Given
    FieldValidationError detail =
        new FieldValidationError("cvv", "is required");
    InvalidPaymentRequestException error = new InvalidPaymentRequestException(List.of(detail));
    // When
    ResponseEntity<RejectedPaymentResponse> response = handler.handleInvalidPayment(error);
    // Then
    assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
    assertEquals(PaymentStatus.REJECTED, response.getBody().status());
    assertEquals(List.of(detail), response.getBody().errors());
  }

  @Test
  void test_idempotencyConflict_conflictResponseReturned() {
    // Given
    IdempotencyConflictException error = new IdempotencyConflictException("Payment is still processing");
    // When
    ResponseEntity<ErrorResponse> response = handler.handleIdempotencyConflict(error);
    // Then
    assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
    assertEquals("Payment is still processing", response.getBody().getMessage());
  }



}
