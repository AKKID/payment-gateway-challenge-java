package com.checkout.payment.gateway.exception;

/** Signals an in-progress duplicate or reuse of a key for a different payment. */
public class IdempotencyConflictException extends RuntimeException {
  /**
   * Creates a conflict that the API maps to HTTP 409.
   *
   * @param message explanation safe to return to the caller
   */
  public IdempotencyConflictException(String message) {
    super(message);
  }
}
