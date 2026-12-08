package com.checkout.payment.gateway.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.checkout.payment.gateway.enums.PaymentStatus;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class BankPaymentModelsTest {
  private final ObjectMapper mapper = new ObjectMapper();

  @Test
  void test_bankRequest_serializesExpectedFieldsAndRedactsToString() throws Exception {
    // Given
    BankPaymentRequest request =
        new BankPaymentRequest("12345678900001", "04/2099", "GBP", 100, "001");
    // When
    String json = mapper.writeValueAsString(request);
    String description = request.toString();
    // Then
    assertEquals(mapper.readTree("""
        {"card_number":"12345678900001","expiry_date":"04/2099",
         "currency":"GBP","amount":100,"cvv":"001"}
        """), mapper.readTree(json));
    assertFalse(description.contains(request.cardNumber()));
    assertFalse(description.contains(request.cvv()));
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void test_bankResponse_deserializesTypedFields(boolean authorized) throws Exception {
    // Given
    String json = "{\"authorized\":" + authorized
        + ",\"authorization_code\":\"code\",\"additional_field\":1}";
    // When
    BankPaymentResponse response = mapper.readValue(json, BankPaymentResponse.class);
    // Then
    assertEquals(authorized, response.authorized());
    assertEquals("code", response.authorizationCode());
  }

  @ParameterizedTest
  @ValueSource(strings = {"\"false\"", "1", "{}", "[]"})
  void test_nonBooleanAuthorization_rejected(String value) {
    // Given
    String json = "{\"authorized\":" + value + "}";
    // When
    Exception error = assertThrows(JsonProcessingException.class,
        () -> mapper.readValue(json, BankPaymentResponse.class));
    // Then
    assertNotNull(error);
  }

  @Test
  void test_rejectedResponse_serializesStatusAndMessage() throws Exception {
    // Given
    RejectedPaymentResponse response =
        new RejectedPaymentResponse(PaymentStatus.REJECTED, "Invalid payment request",
            List.of(new FieldValidationError("amount", "is required")));
    // When
    String json = mapper.writeValueAsString(response);
    // Then
    assertEquals(mapper.readTree("""
        {"status":"Rejected","message":"Invalid payment request",
         "errors":[{"field":"amount","message":"is required"}]}
        """), mapper.readTree(json));
  }
}
