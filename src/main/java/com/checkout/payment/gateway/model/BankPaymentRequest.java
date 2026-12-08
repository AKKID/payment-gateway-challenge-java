package com.checkout.payment.gateway.model;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Simulator authorization payload; sensitive fields are used only for the bank call.
 *
 * @param cardNumber full card number, preserving leading zeroes
 * @param expiryDate card expiry in MM/YYYY format
 * @param currency supported ISO currency code
 * @param amount payment amount in minor currency units
 * @param cvv card security code, preserving leading zeroes
 */
public record BankPaymentRequest(
    @JsonProperty("card_number") String cardNumber,
    @JsonProperty("expiry_date") String expiryDate,
    String currency,
    Integer amount,
    String cvv) {

  /**
   * Returns a redacted description that excludes card details.
   *
   * @return safe description for diagnostics
   */
  @Override
  public String toString() {
    return "BankPaymentRequest[redacted]";
  }
}
