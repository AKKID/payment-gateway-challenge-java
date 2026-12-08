package com.checkout.payment.gateway.configuration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.checkout.payment.gateway.model.PostPaymentRequest;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.web.client.RestTemplate;

class ApplicationConfigurationTest {
  @Test
  void test_clock_usesUtc() {
    // Given
    ApplicationConfiguration configuration = new ApplicationConfiguration();
    // When
    Clock clock = configuration.clock();
    // Then
    assertEquals(ZoneOffset.UTC, clock.getZone());
  }

  @Test
  void test_restTemplate_configuresConnectionAndReadTimeouts() {
    // Given
    ApplicationConfiguration configuration = new ApplicationConfiguration();
    RestTemplateBuilder builder = mock(RestTemplateBuilder.class, RETURNS_SELF);
    RestTemplate expected = new RestTemplate();
    when(builder.build()).thenReturn(expected);
    // When
    RestTemplate actual = configuration.restTemplate(builder);
    // Then
    assertSame(expected, actual);
    verify(builder).setConnectTimeout(Duration.ofSeconds(10));
    verify(builder).setReadTimeout(Duration.ofSeconds(10));
  }
  @ParameterizedTest
  @ValueSource(strings = {
      "{\"amount\":\"100\"}", "{\"amount\":\"\"}", "{\"amount\":1.0}",
      "{\"amount\":true}", "{\"expiry_month\":\"12\"}", "{\"expiry_year\":2099.0}",
      "{\"card_number\":12345678901234}", "{\"cvv\":123}", "{\"currency\":true}"
  })
  void test_coercedFieldType_deserializationRejected(String json) {
    // Given
    Jackson2ObjectMapperBuilder builder = new Jackson2ObjectMapperBuilder();
    new ApplicationConfiguration().strictJsonTypes().customize(builder);
    ObjectMapper mapper = builder.build();
    // When
    JsonProcessingException error = assertThrows(JsonProcessingException.class,
        () -> mapper.readValue(json, PostPaymentRequest.class));
    // Then
    assertNotNull(error);
  }

  @Test
  void test_correctFieldTypes_deserializationAccepted() throws Exception {
    // Given
    Jackson2ObjectMapperBuilder builder = new Jackson2ObjectMapperBuilder();
    new ApplicationConfiguration().strictJsonTypes().customize(builder);
    ObjectMapper mapper = builder.build();
    String json = """
        {"card_number":"00123456789012","expiry_month":12,"expiry_year":2099,
         "currency":"USD","amount":100,"cvv":"001"}
        """;
    // When
    PostPaymentRequest request = mapper.readValue(json, PostPaymentRequest.class);
    // Then
    assertEquals("00123456789012", request.cardNumber());
    assertEquals("001", request.cvv());
    assertEquals(100, request.amount());
  }

}
