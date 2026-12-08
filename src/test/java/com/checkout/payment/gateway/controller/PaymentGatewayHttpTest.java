package com.checkout.payment.gateway.controller;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.checkout.payment.gateway.model.PostPaymentRequest;
import com.checkout.payment.gateway.service.BankClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest
@AutoConfigureMockMvc
class PaymentGatewayHttpTest {
  @Autowired MockMvc mvc;
  @Autowired ObjectMapper mapper;
  @MockBean BankClient bank;
  private final PostPaymentRequest request =
      new PostPaymentRequest("12345678900001", 12, 2099, "USD", 100, "001");

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void test_validPayment_createdAndRetrievable(boolean authorized) throws Exception {
    // Given
    when(bank.authorize(request)).thenReturn(authorized);
    // When
    String response = mvc.perform(post("/payment").header("Idempotency-Key", UUID.randomUUID().toString()).contentType("application/json")
        .content(mapper.writeValueAsString(request)))
        // Then
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.status").value(authorized ? "Authorized" : "Declined"))
        .andExpect(jsonPath("$.cardNumberLastFour").value("0001"))
        .andExpect(jsonPath("$.card_number").doesNotExist())
        .andExpect(jsonPath("$.cvv").doesNotExist())
        .andReturn().getResponse().getContentAsString();
    String id = mapper.readTree(response).get("id").asText();
    mvc.perform(get("/payment/" + id)).andExpect(status().isOk())
        .andExpect(content().json(response, true));
    verify(bank).authorize(request);
  }

  @ParameterizedTest
  @ValueSource(strings = {"{}", "{", "null",
      """
      {"card_number":"12345678900001","expiry_month":12,"expiry_year":2099,"currency":"USD","amount":1.5,"cvv":"001"}
      """})
  void test_invalidBody_rejectedWithoutBankCall(String body) throws Exception {
    // Given: invalid JSON or payment fields
    // When
    mvc.perform(post("/payment").header("Idempotency-Key", UUID.randomUUID().toString()).contentType("application/json").content(body))
        // Then
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.status").value("Rejected"));
    verifyNoInteractions(bank);
  }

  @Test
  void test_bankUnavailable_serviceUnavailable() throws Exception {
    // Given
    when(bank.authorize(request)).thenThrow(
        new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Bank unavailable"));
    // When
    mvc.perform(post("/payment").header("Idempotency-Key", UUID.randomUUID().toString()).contentType("application/json")
        .content(mapper.writeValueAsString(request)))
        // Then
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.message").value("Bank unavailable"));
  }
}
