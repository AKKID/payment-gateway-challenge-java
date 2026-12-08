package com.checkout.payment.gateway.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.checkout.payment.gateway.enums.PaymentStatus;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PaymentModelsTest {
  private final ObjectMapper mapper = new ObjectMapper();

  @Test
  void test_requestJson_leadingZeroesPreserved() throws Exception {
    // Given
    String json = """
        {"card_number":"00123456789012","expiry_month":12,"expiry_year":2099,
         "currency":"USD","amount":100,"cvv":"001"}
        """;
    // When
    PostPaymentRequest request = mapper.readValue(json, PostPaymentRequest.class);
    // Then
    assertEquals("00123456789012", request.cardNumber());
    assertEquals("001", request.cvv());
    assertEquals(12, request.expiryMonth());
    assertEquals(2099, request.expiryYear());
    assertEquals("USD", request.currency());
    assertEquals(100, request.amount());
  }

  @Test
  void test_requestToString_sensitiveFieldsRedacted() {
    // Given
    PostPaymentRequest request = new PostPaymentRequest("12345678901234", 12, 2099, "USD", 100, "123");
    // When
    String result = request.toString();
    // Then
    assertFalse(result.contains(request.cardNumber()));
    assertFalse(result.contains(request.cvv()));
  }

  @Test
  void test_responseSerialization_onlySafePaymentDetailsReturned() throws Exception {
    // Given
    PostPaymentResponse response = new PostPaymentResponse();
    response.setId(UUID.randomUUID());
    response.setStatus(PaymentStatus.AUTHORIZED);
    response.setCardNumberLastFour("0001");
    response.setExpiryMonth(12);
    response.setExpiryYear(2099);
    response.setCurrency("USD");
    response.setAmount(100);
    // When
    JsonNode json = mapper.readTree(mapper.writeValueAsString(response));
    // Then
    assertEquals(7, json.size());
    assertEquals(response.getId().toString(), json.get("id").asText());
    assertEquals("Authorized", json.get("status").asText());
    assertEquals("0001", json.get("cardNumberLastFour").asText());
    assertEquals(12, response.getExpiryMonth());
    assertEquals(2099, response.getExpiryYear());
    assertEquals("USD", response.getCurrency());
    assertEquals(100, response.getAmount());
  }
}
