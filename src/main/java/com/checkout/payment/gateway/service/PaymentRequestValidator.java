package com.checkout.payment.gateway.service;

import com.checkout.payment.gateway.exception.InvalidPaymentRequestException;
import com.checkout.payment.gateway.model.FieldValidationError;
import com.checkout.payment.gateway.model.PostPaymentRequest;
import jakarta.validation.Validator;
import java.time.Clock;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Component;

/** Collects field constraints and checks combined card expiry before bank execution. */
@Component
public class PaymentRequestValidator {
  private final Validator validator;
  private final Clock clock;

  /**
   * Creates validation using an explicit source of calendar time.
   *
   * @param validator Jakarta field-constraint validator
   * @param clock clock used to determine the current expiry month
   */
  public PaymentRequestValidator(Validator validator, Clock clock) {
    this.validator = validator;
    this.clock = clock;
  }

  /**
   * Validates required fields and formats, then checks expiry when field constraints pass.
   * Cards remain valid throughout the current month.
   *
   * @param request payment request, which may be null
   * @throws InvalidPaymentRequestException if input is missing, invalid, or expired
   */
  public void validate(PostPaymentRequest request) {
    if (request == null) {
      throw new InvalidPaymentRequestException(
          List.of(new FieldValidationError("request", "is required")));
    }
    List<FieldValidationError> errors = new ArrayList<>();
    validator.validate(request).forEach(violation -> errors.add(new FieldValidationError(
        fieldName(violation.getPropertyPath().toString()), violation.getMessage())));
    // Only construct the expiry date after field constraints have passed.
    if (errors.isEmpty()
        && YearMonth.of(request.expiryYear(), request.expiryMonth()).isBefore(YearMonth.now(clock))) {
      errors.add(new FieldValidationError(
          "expiry_date", "Card expiry must be in the current month or later"));
    }
    if (!errors.isEmpty()) {
      throw new InvalidPaymentRequestException(errors.stream()
          .distinct()
          .sorted(Comparator.comparing(FieldValidationError::field)
              .thenComparing(FieldValidationError::message))
          .toList());
    }
  }

  /**
   * Converts Java property names to the JSON names used in validation responses.
   *
   * @param property constraint property path
   * @return corresponding request field name
   */
  private String fieldName(String property) {
    return switch (property) {
      case "cardNumber" -> "card_number";
      case "expiryMonth" -> "expiry_month";
      case "expiryYear" -> "expiry_year";
      default -> property;
    };
  }
}
