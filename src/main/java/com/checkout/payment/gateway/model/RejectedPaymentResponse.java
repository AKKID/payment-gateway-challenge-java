package com.checkout.payment.gateway.model;

import com.checkout.payment.gateway.enums.PaymentStatus;
import java.util.List;

/**
 * Typed response for rejected input.
 *
 * @param status rejection status
 * @param message overall explanation of the rejection
 * @param errors immutable field-level validation details
 */
public record RejectedPaymentResponse(
    PaymentStatus status, String message, List<FieldValidationError> errors) {
  /**
   * Copies validation details so callers cannot modify the response through the input list.
   *
   * @param status rejection status
   * @param message overall rejection message
   * @param errors validation details to copy
   */
  public RejectedPaymentResponse {
    errors = List.copyOf(errors);
  }
}
