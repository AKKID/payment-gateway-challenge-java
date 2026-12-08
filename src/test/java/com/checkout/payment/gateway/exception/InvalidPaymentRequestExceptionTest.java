package com.checkout.payment.gateway.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.checkout.payment.gateway.model.FieldValidationError;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class InvalidPaymentRequestExceptionTest {
  @Test
  void test_errorDetails_immutableSnapshotRetained() {
    // Given
    List<FieldValidationError> errors = new ArrayList<>();
    errors.add(new FieldValidationError("cvv", "is required"));
    // When
    InvalidPaymentRequestException exception = new InvalidPaymentRequestException(errors);
    errors.clear();
    // Then
    assertEquals("Invalid payment request", exception.getMessage());
    assertEquals(List.of(new FieldValidationError("cvv", "is required")), exception.getErrors());
    assertThrows(UnsupportedOperationException.class, () -> exception.getErrors().clear());
  }
}
