package com.checkout.payment.gateway.metrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.checkout.payment.gateway.model.PostPaymentRequest;
import com.checkout.payment.gateway.service.BankClient;
import com.fasterxml.jackson.databind.JsonNode;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureObservability
class PaymentMetricsHttpTest {
  @Autowired TestRestTemplate http;
  @Autowired MeterRegistry registry;
  @MockBean BankClient bank;

  @Test
  void test_paymentExecuted_httpAndStageMetricsAvailable() {
    // Given
    when(bank.authorize(any(PostPaymentRequest.class))).thenReturn(true);
    PostPaymentRequest request =
        new PostPaymentRequest("12345678900001", 12, 2099, "USD", 100, "001");
    HttpHeaders headers = new HttpHeaders();
    headers.set("Idempotency-Key", UUID.randomUUID().toString());
    // When
    ResponseEntity<JsonNode> payment = http.postForEntity("/payment",
        new HttpEntity<>(request, headers), JsonNode.class);
    ResponseEntity<JsonNode> stage = http.getForEntity(
        "/actuator/metrics/payment.gateway.duration?tag=stage:bank&tag=outcome:success", JsonNode.class);
    ResponseEntity<String> scrape = http.getForEntity("/actuator/prometheus", String.class);
    // Then
    assertEquals(HttpStatus.CREATED, payment.getStatusCode());
    assertEquals(HttpStatus.OK, stage.getStatusCode());
    assertEquals("payment.gateway.duration", stage.getBody().get("name").asText());
    assertTrue(stage.getBody().get("measurements").size() >= 3);
    Timer requests = registry.find("http.server.requests")
        .tags("uri", "/payment", "method", "POST", "status", "201").timer();
    assertNotNull(requests);
    assertTrue(requests.count() >= 1);
    assertEquals(HttpStatus.OK, scrape.getStatusCode());
    assertTrue(scrape.getBody().contains("payment_gateway_duration_seconds_bucket"));
    assertTrue(scrape.getBody().contains("http_server_requests_seconds_bucket"));
  }
}
