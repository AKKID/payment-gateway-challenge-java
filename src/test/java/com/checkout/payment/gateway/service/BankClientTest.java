package com.checkout.payment.gateway.service;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.checkout.payment.gateway.model.PostPaymentRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

class BankClientTest {
  private MockRestServiceServer server;
  private BankClient client;
  private final PostPaymentRequest request =
      new PostPaymentRequest("12345678900001", 4, 2099, "GBP", 100, "001");

  @BeforeEach
  void setUp() {
    RestTemplate template = new RestTemplate();
    server = MockRestServiceServer.bindTo(template).build();
    client = new BankClient(template, "http://bank/payments");
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void test_validBankResponse_decisionReturned(boolean authorized) {
    // Given
    server.expect(requestTo("http://bank/payments")).andExpect(method(HttpMethod.POST))
        .andExpect(content().json("""
            {"card_number":"12345678900001","expiry_date":"04/2099",
             "currency":"GBP","amount":100,"cvv":"001"}
            """, true))
        .andRespond(withSuccess("{\"authorized\":" + authorized + "}", MediaType.APPLICATION_JSON));
    // When
    boolean result = client.authorize(request);
    // Then
    assertEquals(authorized, result);
    server.verify();
  }

  @ParameterizedTest
  @ValueSource(strings = {"{}", "{\"authorized\":null}", "{\"authorized\":\"false\"}", "invalid", ""})
  void test_invalidBankBody_serviceUnavailable(String body) {
    // Given
    server.expect(requestTo("http://bank/payments")).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
    // When
    ResponseStatusException exception = assertThrows(ResponseStatusException.class, () -> client.authorize(request));
    // Then
    assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatusCode());
    server.verify();
  }

  @Test
  void test_bankError_serviceUnavailable() {
    // Given
    server.expect(requestTo("http://bank/payments")).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
    // When
    ResponseStatusException exception = assertThrows(ResponseStatusException.class, () -> client.authorize(request));
    // Then
    assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatusCode());
    server.verify();
  }

  @Test
  void test_connectionFailure_serviceUnavailable() {
    // Given
    server.expect(requestTo("http://bank/payments"))
        .andRespond(withException(new java.io.IOException("Timeout")));
    // When
    ResponseStatusException exception = assertThrows(ResponseStatusException.class, () -> client.authorize(request));
    // Then
    assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatusCode());
  }
}
