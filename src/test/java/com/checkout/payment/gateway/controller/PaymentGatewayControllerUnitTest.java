package com.checkout.payment.gateway.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.checkout.payment.gateway.model.PostPaymentRequest;
import com.checkout.payment.gateway.model.PostPaymentResponse;
import com.checkout.payment.gateway.service.PaymentGatewayService;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class PaymentGatewayControllerUnitTest {
  private final PaymentGatewayService service = mock(PaymentGatewayService.class);
  private final PaymentGatewayController controller = new PaymentGatewayController(service);

  @Test
  void test_processPayment_createdResponse() {
    // Given
    PostPaymentRequest request = new PostPaymentRequest("12345678901234", 12, 2099, "USD", 100, "123");
    PostPaymentResponse payment = new PostPaymentResponse();
    when(service.processPayment(request, "test-key")).thenReturn(payment);
    // When
    ResponseEntity<PostPaymentResponse> response = controller.processPayment(request, "test-key");
    // Then
    assertEquals(HttpStatus.CREATED, response.getStatusCode());
    assertSame(payment, response.getBody());
  }

  @Test
  void test_getPayment_okResponse() {
    // Given
    UUID id = UUID.randomUUID();
    PostPaymentResponse payment = new PostPaymentResponse();
    when(service.getPaymentById(id)).thenReturn(payment);
    // When
    ResponseEntity<PostPaymentResponse> response = controller.getPostPaymentEventById(id);
    // Then
    assertEquals(HttpStatus.OK, response.getStatusCode());
    assertSame(payment, response.getBody());
  }
  @Test
  void test_missingIdempotencyKey_forwardedToService() {
    // Given
    PostPaymentRequest request = new PostPaymentRequest("12345678901234", 12, 2099, "USD", 100, "123");
    PostPaymentResponse payment = new PostPaymentResponse();
    when(service.processPayment(request, null)).thenReturn(payment);
    // When
    ResponseEntity<PostPaymentResponse> response = controller.processPayment(request, null);
    // Then
    assertEquals(HttpStatus.CREATED, response.getStatusCode());
    assertSame(payment, response.getBody());
  }

}
