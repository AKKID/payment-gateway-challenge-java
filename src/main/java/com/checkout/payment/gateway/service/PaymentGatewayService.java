package com.checkout.payment.gateway.service;

import com.checkout.payment.gateway.enums.PaymentStatus;
import com.checkout.payment.gateway.exception.EventProcessingException;
import com.checkout.payment.gateway.metrics.PaymentMetrics;
import com.checkout.payment.gateway.model.PostPaymentRequest;
import com.checkout.payment.gateway.model.PostPaymentResponse;
import com.checkout.payment.gateway.repository.PaymentsRepository;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class PaymentGatewayService {
  private final PaymentsRepository paymentsRepository;
  private final PaymentRequestValidator validator;
  private final BankClient bankClient;
  private final PaymentMetrics metrics;
  private final IdempotencyService idempotencyService;

  public PaymentGatewayService(PaymentsRepository paymentsRepository,
      PaymentRequestValidator validator, BankClient bankClient, PaymentMetrics metrics,
      IdempotencyService idempotencyService) {
    this.paymentsRepository = paymentsRepository;
    this.validator = validator;
    this.bankClient = bankClient;
    this.metrics = metrics;
    this.idempotencyService = idempotencyService;
  }

  public PostPaymentResponse getPaymentById(UUID id) {
    return paymentsRepository.get(id).orElseThrow(() -> new EventProcessingException("Payment not found"));
  }

  public PostPaymentResponse processPayment(PostPaymentRequest request, String idempotencyKey) {
    validator.validate(request);
    if (idempotencyKey == null) {
      return createPayment(request);
    }
    return idempotencyService.execute(idempotencyKey, request, () -> createPayment(request));
  }

  private PostPaymentResponse createPayment(PostPaymentRequest request) {
    boolean authorized = metrics.record("bank", () -> bankClient.authorize(request));
    PostPaymentResponse payment = new PostPaymentResponse();
    payment.setId(UUID.randomUUID());
    payment.setStatus(authorized ? PaymentStatus.AUTHORIZED : PaymentStatus.DECLINED);
    payment.setCardNumberLastFour(request.cardNumber().substring(request.cardNumber().length() - 4));
    payment.setExpiryMonth(request.expiryMonth());
    payment.setExpiryYear(request.expiryYear());
    payment.setCurrency(request.currency());
    payment.setAmount(request.amount());
    paymentsRepository.add(payment);
    return payment;
  }
}
