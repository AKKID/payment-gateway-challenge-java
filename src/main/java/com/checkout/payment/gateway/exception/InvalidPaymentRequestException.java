package com.checkout.payment.gateway.exception;

import com.checkout.payment.gateway.model.FieldValidationError;
import java.util.List;

/** Reports invalid payment input using immutable, value-free field details. */
public class InvalidPaymentRequestException extends RuntimeException {
  private final List<FieldValidationError> errors;

  /**
   * Creates a rejection with a defensive copy of its details.
   *
   * @param errors field errors safe to return to the caller
   */
  public InvalidPaymentRequestException(List<FieldValidationError> errors) {
    super("Invalid payment request");
    this.errors = List.copyOf(errors);
  }

  /**
   * Returns the immutable details used to build the rejection response.
   *
   * @return field errors without submitted values
   */
  public List<FieldValidationError> getErrors() {
    return errors;
  }
}
