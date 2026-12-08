package com.checkout.payment.gateway.model;

/**
 * Actionable validation detail without the submitted value.
 *
 * @param field request JSON field name, header name, or request for a body-level error
 * @param message explanation of the missing or invalid input
 */
public record FieldValidationError(String field, String message) {
}
