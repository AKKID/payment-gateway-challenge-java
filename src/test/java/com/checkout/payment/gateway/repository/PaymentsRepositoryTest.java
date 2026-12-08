package com.checkout.payment.gateway.repository;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.checkout.payment.gateway.model.PostPaymentResponse;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PaymentsRepositoryTest {
  @Test
  void test_savedPayment_retrievable() {
    // Given
    PaymentsRepository repository = new PaymentsRepository();
    PostPaymentResponse payment = new PostPaymentResponse();
    payment.setId(UUID.randomUUID());
    // When
    repository.add(payment);
    // Then
    assertSame(payment, repository.get(payment.getId()).orElseThrow());
  }

  @Test
  void test_unknownId_emptyResult() {
    // Given
    PaymentsRepository repository = new PaymentsRepository();
    // When
    Optional<PostPaymentResponse> result = repository.get(UUID.randomUUID());
    // Then
    assertTrue(result.isEmpty());
  }
}
