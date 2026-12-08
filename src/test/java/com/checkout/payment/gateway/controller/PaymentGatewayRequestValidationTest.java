package com.checkout.payment.gateway.controller;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.checkout.payment.gateway.service.BankClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
class PaymentGatewayRequestValidationTest {
  @Autowired MockMvc mvc;
  @MockBean BankClient bank;

  @ParameterizedTest
  @ValueSource(strings = {"{}", """
      {"card_number":"12345678901234","expiry_month":12,"expiry_year":2000,
       "currency":"USD","amount":100,"cvv":"123"}
      """, """
      {"card_number":"12345678901234","expiry_month":12,"expiry_year":2099,
       "currency":"JPY","amount":100,"cvv":"123"}
      """})
  void test_invalidRequest_rejectedBeforeBankCall(String json) throws Exception {
    // Given: an invalid payment request
    // When
    ResultActions result = mvc.perform(post("/payment").header("Idempotency-Key", UUID.randomUUID().toString()).contentType("application/json").content(json));
    // Then
    result.andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.status").value("Rejected"))
        .andExpect(jsonPath("$.message").value("Invalid payment request"));
    verifyNoInteractions(bank);
  }

  @Test
  void test_missingFields_allRequiredFieldsReported() throws Exception {
    // Given
    String json = "{}";
    // When
    ResultActions result = mvc.perform(post("/payment").header("Idempotency-Key", UUID.randomUUID().toString()).contentType("application/json").content(json));
    // Then
    result.andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors.length()").value(6))
        .andExpect(jsonPath("$.errors[*].field", org.hamcrest.Matchers.containsInAnyOrder(
            "card_number", "expiry_month", "expiry_year", "currency", "amount", "cvv")))
        .andExpect(jsonPath("$.errors[*].message", org.hamcrest.Matchers.everyItem(
            org.hamcrest.Matchers.is("is required"))));
    verifyNoInteractions(bank);
  }

  @ParameterizedTest
  @CsvSource({
      "card_number,123,must contain 14 to 19 digits",
      "expiry_month,13,must be between 1 and 12",
      "expiry_year,2000,Card expiry must be in the current month or later",
      "currency,JPY,'must be one of USD, GBP, EUR'",
      "cvv,12,must contain 3 or 4 digits"
  })
  void test_invalidField_specificErrorReturned(String field, String value, String message) throws Exception {
    // Given
    com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
    com.fasterxml.jackson.databind.node.ObjectNode json = mapper.createObjectNode();
    json.put("card_number", "12345678900001");
    json.put("expiry_month", 12);
    json.put("expiry_year", 2099);
    json.put("currency", "USD");
    json.put("amount", 100);
    json.put("cvv", "001");
    if (field.startsWith("expiry_")) {
      json.put(field, Integer.parseInt(value));
    } else {
      json.put(field, value);
    }
    String expectedField = field.equals("expiry_year") ? "expiry_date" : field;
    // When
    ResultActions result = mvc.perform(post("/payment").header("Idempotency-Key", UUID.randomUUID().toString()).contentType("application/json")
        .content(mapper.writeValueAsString(json)));
    // Then
    result.andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors[0].field").value(expectedField))
        .andExpect(jsonPath("$.errors[0].message").value(message))
        .andExpect(jsonPath("$.errors[0].rejectedValue").doesNotExist());
    verifyNoInteractions(bank);
  }

  @ParameterizedTest
  @ValueSource(strings = {"1.5", "2147483648", "\"notAnInteger\""})
  void test_invalidAmountType_fieldAndExpectedTypeReported(String amount) throws Exception {
    // Given
    String json = """
        {"card_number":"12345678900001","expiry_month":12,"expiry_year":2099,
         "currency":"USD","amount":%s,"cvv":"001"}
        """.formatted(amount);
    // When
    ResultActions result = mvc.perform(post("/payment").header("Idempotency-Key", UUID.randomUUID().toString()).contentType("application/json").content(json));
    // Then
    result.andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors[0].field").value("amount"))
        .andExpect(jsonPath("$.errors[0].message").value("must be an integer within the 32-bit range"));
    verifyNoInteractions(bank);
  }

  @Test
  void test_malformedJson_safeBodyErrorReturned() throws Exception {
    // Given
    String json = "{";
    // When
    ResultActions result = mvc.perform(post("/payment").header("Idempotency-Key", UUID.randomUUID().toString()).contentType("application/json").content(json));
    // Then
    result.andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors[0].field").value("request"))
        .andExpect(jsonPath("$.errors[0].message").value("must contain a valid JSON payment object"));
    verifyNoInteractions(bank);
  }

  static Stream<Arguments> wrongFieldTypes() {
    return Stream.of("card_number", "expiry_month", "expiry_year", "currency", "amount", "cvv")
        .flatMap(field -> {
          Stream<String> tokens = field.equals("amount") || field.startsWith("expiry_")
              ? Stream.of("\"100\"", "\"\"", "\" \"", "1.0", "1e2", "true", "{}", "[]")
              : Stream.of("123", "1.5", "true", "{}", "[]");
          return tokens.map(token -> Arguments.of(field, token));
        });
  }

  @ParameterizedTest
  @MethodSource("wrongFieldTypes")
  void test_wrongJsonFieldType_rejectedBeforeBankCall(String field, String token) throws Exception {
    // Given
    ObjectMapper mapper = new ObjectMapper();
    ObjectNode json = (ObjectNode) mapper.readTree("""
        {"card_number":"12345678900001","expiry_month":12,"expiry_year":2099,
         "currency":"USD","amount":100,"cvv":"001"}
        """);
    json.set(field, mapper.readTree(token));
    String expectedMessage = field.equals("amount") || field.startsWith("expiry_")
        ? "must be an integer within the 32-bit range" : "must be a string";
    // When
    ResultActions result = mvc.perform(post("/payment").header("Idempotency-Key", UUID.randomUUID().toString()).contentType("application/json")
        .content(mapper.writeValueAsString(json)));
    // Then
    result.andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.status").value("Rejected"))
        .andExpect(jsonPath("$.errors[0].field").value(field))
        .andExpect(jsonPath("$.errors[0].message").value(expectedMessage));
    verifyNoInteractions(bank);
  }

}
