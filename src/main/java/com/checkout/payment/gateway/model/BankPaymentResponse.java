package com.checkout.payment.gateway.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import java.io.IOException;

/**
 * Bank decision received from the simulator; unrelated response fields are ignored.
 *
 * @param authorized authorization decision, or null when absent from the response
 * @param authorizationCode bank authorization reference, when supplied
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record BankPaymentResponse(
    @JsonDeserialize(using = StrictBooleanDeserializer.class) Boolean authorized,
    @JsonProperty("authorization_code") String authorizationCode) {

  /** Rejects scalar coercion so authorization decisions require JSON boolean tokens. */
  public static class StrictBooleanDeserializer extends JsonDeserializer<Boolean> {
    /**
     * Reads a JSON boolean and delegates unexpected token errors to Jackson.
     *
     * @param parser parser positioned at the authorization value
     * @param context Jackson deserialization context
     * @return the boolean decision
     * @throws IOException if the value cannot be read as a boolean
     */
    @Override
    public Boolean deserialize(JsonParser parser, DeserializationContext context) throws IOException {
      if (parser.currentToken() == JsonToken.VALUE_TRUE) {
        return Boolean.TRUE;
      }
      if (parser.currentToken() == JsonToken.VALUE_FALSE) {
        return Boolean.FALSE;
      }
      return (Boolean) context.handleUnexpectedToken(Boolean.class, parser);
    }
  }
}
