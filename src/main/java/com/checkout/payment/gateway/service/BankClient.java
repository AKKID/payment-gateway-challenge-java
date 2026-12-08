package com.checkout.payment.gateway.service;

import com.checkout.payment.gateway.model.BankPaymentRequest;
import com.checkout.payment.gateway.model.BankPaymentResponse;
import com.checkout.payment.gateway.model.PostPaymentRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Maps gateway requests to the bank simulator's HTTP contract.
 * Makes one attempt and hides bank error bodies from API callers.
 */
@Component
public class BankClient {
  private final RestTemplate restTemplate;
  private final String paymentsUrl;

  /**
   * Creates the bank adapter with the configured transport and endpoint.
   *
   * @param restTemplate HTTP client configured with transport timeouts
   * @param paymentsUrl simulator authorization endpoint
   */
  public BankClient(RestTemplate restTemplate,
      @Value("${bank.payments-url:http://localhost:8080/payments}") String paymentsUrl) {
    this.restTemplate = restTemplate;
    this.paymentsUrl = paymentsUrl;
  }

  /**
   * Submits a previously validated payment for authorization without automatic retries.
   *
   * @param request validated card payment request
   * @return true for authorization, false for a bank decline
   * @throws ResponseStatusException with HTTP 503 on transport or response failures;
   *     this does not prove that the bank performed no operation
   */
  public boolean authorize(PostPaymentRequest request) {
    try {
      BankPaymentRequest body = new BankPaymentRequest(
          request.cardNumber(),
          String.format("%02d/%04d", request.expiryMonth(), request.expiryYear()),
          request.currency(), request.amount(), request.cvv());
      BankPaymentResponse response =
          restTemplate.postForObject(paymentsUrl, body, BankPaymentResponse.class);
      if (response == null || response.authorized() == null) {
        throw new RestClientException("Invalid bank response");
      }
      return response.authorized();
    } catch (RestClientException ex) {
      // Do not propagate bank response bodies, which may contain sensitive data.
      throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Bank unavailable");
    }
  }
}
