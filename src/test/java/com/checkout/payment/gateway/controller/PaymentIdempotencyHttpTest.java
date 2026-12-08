package com.checkout.payment.gateway.controller;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest
@AutoConfigureMockMvc
class PaymentIdempotencyHttpTest {
  @Autowired MockMvc mvc;
  @Autowired ObjectMapper mapper;
  @MockBean BankClient bank;
  private final PostPaymentRequest request =
      new PostPaymentRequest("12345678900001", 12, 2099, "USD", 100, "001");

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void test_completedDuplicate_originalStatusAndBodyReplayed(boolean authorized) throws Exception {
    // Given
    String key = UUID.randomUUID().toString();
    String json = mapper.writeValueAsString(request);
    when(bank.authorize(request)).thenReturn(authorized);
    // When
    String first = mvc.perform(post("/payment").header("Idempotency-Key", key)
        .contentType("application/json").content(json))
        .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    ResultActions replay = mvc.perform(post("/payment").header("Idempotency-Key", key)
        .contentType("application/json").content(json));
    // Then
    replay.andExpect(status().isCreated()).andExpect(content().json(first, true));
    verify(bank, times(1)).authorize(request);
  }

  @Test
  void test_changedRequest_sameKeyReturnsConflict() throws Exception {
    // Given
    String key = UUID.randomUUID().toString();
    when(bank.authorize(request)).thenReturn(true);
    mvc.perform(post("/payment").header("Idempotency-Key", key)
        .contentType("application/json").content(mapper.writeValueAsString(request)))
        .andExpect(status().isCreated());
    PostPaymentRequest changed = new PostPaymentRequest(
        request.cardNumber(), 12, 2099, "USD", 200, request.cvv());
    // When
    ResultActions result = mvc.perform(post("/payment").header("Idempotency-Key", key)
        .contentType("application/json").content(mapper.writeValueAsString(changed)));
    // Then
    result.andExpect(status().isConflict())
        .andExpect(jsonPath("$.message").value("Idempotency key was used with a different request"));
    verify(bank, times(1)).authorize(request);
  }

  @Test
  void test_missingKey_eachSubmissionCreatesPayment() throws Exception {
    // Given
    String json = mapper.writeValueAsString(request);
    when(bank.authorize(request)).thenReturn(true);
    // When
    String first = mvc.perform(post("/payment").contentType("application/json").content(json))
        .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    String second = mvc.perform(post("/payment").contentType("application/json").content(json))
        .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    // Then
    assertNotEquals(
        mapper.readTree(first).get("id").asText(), mapper.readTree(second).get("id").asText());
    verify(bank, times(2)).authorize(request);
  }

  @Test
  void test_invalidRequest_keyAvailableForCorrectedRequest() throws Exception {
    // Given
    String key = UUID.randomUUID().toString();
    when(bank.authorize(request)).thenReturn(true);
    // When
    ResultActions invalid = mvc.perform(post("/payment").header("Idempotency-Key", key)
        .contentType("application/json").content("{}"));
    ResultActions corrected = mvc.perform(post("/payment").header("Idempotency-Key", key)
        .contentType("application/json").content(mapper.writeValueAsString(request)));
    // Then
    invalid.andExpect(status().isBadRequest());
    corrected.andExpect(status().isCreated());
    verify(bank, times(1)).authorize(request);
  }

  @Test
  void test_bankUnavailable_sameKeyRetriesAndCompletedResponseReplays() throws Exception {
    // Given
    String key = UUID.randomUUID().toString();
    String json = mapper.writeValueAsString(request);
    when(bank.authorize(request))
        .thenThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Bank unavailable"))
        .thenReturn(true);
    // When
    ResultActions first = mvc.perform(post("/payment").header("Idempotency-Key", key)
        .contentType("application/json").content(json));
    String recovered = mvc.perform(post("/payment").header("Idempotency-Key", key)
        .contentType("application/json").content(json))
        .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    ResultActions replay = mvc.perform(post("/payment").header("Idempotency-Key", key)
        .contentType("application/json").content(json));
    // Then
    first.andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.message").value("Bank unavailable"));
    replay.andExpect(status().isCreated()).andExpect(content().json(recovered, true));
    verify(bank, times(2)).authorize(request);
  }

  @ParameterizedTest
  @ValueSource(strings = {"", " ", "invalid!"})
  void test_invalidSuppliedKey_rejectedWithoutBankCall(String key) throws Exception {
    // Given
    String json = mapper.writeValueAsString(request);
    // When
    ResultActions result = mvc.perform(post("/payment").header("Idempotency-Key", key)
        .contentType("application/json").content(json));
    // Then
    result.andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors[0].field").value("Idempotency-Key"));
    verifyNoInteractions(bank);
  }
}
