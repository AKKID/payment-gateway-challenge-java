package com.checkout.payment.gateway.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record PostPaymentRequest(
    @NotNull(message = "is required") @Pattern(regexp = "[0-9]{14,19}", message = "must contain 14 to 19 digits")
    @JsonProperty("card_number") String cardNumber,
    @NotNull(message = "is required") @Min(value = 1, message = "must be between 1 and 12")
    @Max(value = 12, message = "must be between 1 and 12")
    @JsonProperty("expiry_month") Integer expiryMonth,
    @NotNull(message = "is required") @Min(value = 1, message = "must be between 1 and 9999")
    @Max(value = 9999, message = "must be between 1 and 9999")
    @JsonProperty("expiry_year") Integer expiryYear,
    @NotNull(message = "is required") @Pattern(regexp = "USD|GBP|EUR", message = "must be one of USD, GBP, EUR") String currency,
    @NotNull(message = "is required") Integer amount,
    @NotNull(message = "is required") @Pattern(regexp = "[0-9]{3,4}", message = "must contain 3 or 4 digits") String cvv) {

  @Override
  public String toString() {
    return "PostPaymentRequest[redacted]";
  }
}
