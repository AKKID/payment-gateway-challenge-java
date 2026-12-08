package com.checkout.payment.gateway.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.checkout.payment.gateway.exception.InvalidPaymentRequestException;
import com.checkout.payment.gateway.model.FieldValidationError;
import com.checkout.payment.gateway.model.PostPaymentRequest;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class PaymentRequestValidatorTest {
  private static ValidatorFactory factory;
  private static PaymentRequestValidator validator;

  @BeforeAll
  static void setUp() {
    factory = Validation.buildDefaultValidatorFactory();
    validator = new PaymentRequestValidator(factory.getValidator(),
        Clock.fixed(Instant.parse("2026-12-07T00:00:00Z"), ZoneOffset.UTC));
  }

  @AfterAll
  static void tearDown() {
    factory.close();
  }

  static Stream<PostPaymentRequest> invalidRequests() {
    return Stream.of(
        null,
        new PostPaymentRequest(null, 12, 2026, "USD", 100, "123"),
        new PostPaymentRequest("1234567890123", 12, 2026, "USD", 100, "123"),
        new PostPaymentRequest("12345678901234567890", 12, 2026, "USD", 100, "123"),
        new PostPaymentRequest("1234567890123x", 12, 2026, "USD", 100, "123"),
        new PostPaymentRequest("12345678901234", null, 2026, "USD", 100, "123"),
        new PostPaymentRequest("12345678901234", 0, 2026, "USD", 100, "123"),
        new PostPaymentRequest("12345678901234", 13, 2026, "USD", 100, "123"),
        new PostPaymentRequest("12345678901234", 12, null, "USD", 100, "123"),
        new PostPaymentRequest("12345678901234", 12, 0, "USD", 100, "123"),
        new PostPaymentRequest("12345678901234", 12, 10000, "USD", 100, "123"),
        new PostPaymentRequest("12345678901234", 11, 2026, "USD", 100, "123"),
        new PostPaymentRequest("12345678901234", 12, 2025, "USD", 100, "123"),
        new PostPaymentRequest("12345678901234", 12, 2026, null, 100, "123"),
        new PostPaymentRequest("12345678901234", 12, 2026, "JPY", 100, "123"),
        new PostPaymentRequest("12345678901234", 12, 2026, "usd", 100, "123"),
        new PostPaymentRequest("12345678901234", 12, 2026, "US", 100, "123"),
        new PostPaymentRequest("12345678901234", 12, 2026, "USD", null, "123"),
        new PostPaymentRequest("12345678901234", 12, 2026, "USD", 100, null),
        new PostPaymentRequest("12345678901234", 12, 2026, "USD", 100, "12"),
        new PostPaymentRequest("12345678901234", 12, 2026, "USD", 100, "12345"),
        new PostPaymentRequest("12345678901234", 12, 2026, "USD", 100, "1x3"));
  }

  @ParameterizedTest
  @MethodSource("invalidRequests")
  void test_invalidRequest_rejected(PostPaymentRequest request) {
    // Given: an invalid request
    // When
    InvalidPaymentRequestException error = assertThrows(InvalidPaymentRequestException.class, () -> validator.validate(request));
    // Then
    assertEquals("Invalid payment request", error.getMessage());
    assertFalse(error.getErrors().isEmpty());
  }

  @Test
  void test_validBoundaries_accepted() {
    // Given
    Stream<PostPaymentRequest> requests = Stream.of(
        new PostPaymentRequest("12345678901234", 12, 2026, "USD", 0, "001"),
        new PostPaymentRequest("1234567890123456789", 1, 2027, "GBP", -1, "0001"),
        new PostPaymentRequest("12345678901234", 12, 2027, "EUR", Integer.MAX_VALUE, "123"));
    // When
    List<Boolean> errors = requests.map(request -> {
      try {
        validator.validate(request);
        return false;
      } catch (InvalidPaymentRequestException ex) {
        return true;
      }
    }).toList();
    // Then
    assertEquals(List.of(false, false, false), errors);
  }
  @Test
  void test_multipleInvalidFields_allErrorsReportedInOrder() {
    // Given
    PostPaymentRequest request = new PostPaymentRequest(null, 13, 2099, "JPY", 100, null);
    // When
    InvalidPaymentRequestException error = assertThrows(
        InvalidPaymentRequestException.class, () -> validator.validate(request));
    // Then
    assertEquals(List.of("card_number", "currency", "cvv", "expiry_month"),
        error.getErrors().stream().map(FieldValidationError::field).toList());
  }

  @Test
  void test_expiredCard_expiryDateErrorReturned() {
    // Given
    PostPaymentRequest request =
        new PostPaymentRequest("12345678901234", 11, 2026, "USD", 100, "123");
    // When
    InvalidPaymentRequestException error = assertThrows(
        InvalidPaymentRequestException.class, () -> validator.validate(request));
    // Then
    assertEquals("expiry_date", error.getErrors().get(0).field());
    assertEquals("Card expiry must be in the current month or later",
        error.getErrors().get(0).message());
  }

}
