package com.checkout.payment.gateway.model;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class PostPaymentRequestValidationTest {
  private static ValidatorFactory factory;
  private static Validator validator;

  @BeforeAll
  static void setUp() {
    factory = Validation.buildDefaultValidatorFactory();
    validator = factory.getValidator();
  }

  @AfterAll
  static void tearDown() {
    factory.close();
  }

  static Stream<PostPaymentRequest> invalidRequests() {
    return Stream.of(
        new PostPaymentRequest(null, 12, 2099, "USD", 100, "123"),
        new PostPaymentRequest("1234567890123", 12, 2099, "USD", 100, "123"),
        new PostPaymentRequest("12345678901234567890", 12, 2099, "USD", 100, "123"),
        new PostPaymentRequest("1234567890123x", 12, 2099, "USD", 100, "123"),
        new PostPaymentRequest("12345678901234", null, 2099, "USD", 100, "123"),
        new PostPaymentRequest("12345678901234", 0, 2099, "USD", 100, "123"),
        new PostPaymentRequest("12345678901234", 13, 2099, "USD", 100, "123"),
        new PostPaymentRequest("12345678901234", 12, null, "USD", 100, "123"),
        new PostPaymentRequest("12345678901234", 12, 0, "USD", 100, "123"),
        new PostPaymentRequest("12345678901234", 12, 10000, "USD", 100, "123"),
        new PostPaymentRequest("12345678901234", 12, 2099, null, 100, "123"),
        new PostPaymentRequest("12345678901234", 12, 2099, "JPY", 100, "123"),
        new PostPaymentRequest("12345678901234", 12, 2099, "usd", 100, "123"),
        new PostPaymentRequest("12345678901234", 12, 2099, "USD", null, "123"),
        new PostPaymentRequest("12345678901234", 12, 2099, "USD", 100, null),
        new PostPaymentRequest("12345678901234", 12, 2099, "USD", 100, "12"),
        new PostPaymentRequest("12345678901234", 12, 2099, "USD", 100, "12345"),
        new PostPaymentRequest("12345678901234", 12, 2099, "USD", 100, "1x3"));
  }

  @ParameterizedTest
  @MethodSource("invalidRequests")
  void test_invalidField_constraintViolationReturned(PostPaymentRequest request) {
    // Given: a request violating at least one constraint
    // When
    Set<ConstraintViolation<PostPaymentRequest>> violations = validator.validate(request);
    // Then
    assertFalse(violations.isEmpty());
  }

  static Stream<PostPaymentRequest> validRequests() {
    return Stream.of(
        new PostPaymentRequest("12345678901234", 1, 2099, "USD", 0, "001"),
        new PostPaymentRequest("1234567890123456789", 12, 2099, "GBP", -1, "0001"),
        new PostPaymentRequest("12345678901234", 12, 2099, "EUR", Integer.MAX_VALUE, "123"));
  }

  @ParameterizedTest
  @MethodSource("validRequests")
  void test_validRequest_noConstraintViolations(PostPaymentRequest request) {
    // Given: a valid request at the field boundaries
    // When
    Set<ConstraintViolation<PostPaymentRequest>> violations = validator.validate(request);
    // Then
    assertTrue(violations.isEmpty());
  }

}
