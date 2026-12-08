package com.checkout.payment.gateway.exception;

import com.checkout.payment.gateway.enums.PaymentStatus;
import com.checkout.payment.gateway.model.ErrorResponse;
import com.checkout.payment.gateway.model.FieldValidationError;
import com.checkout.payment.gateway.model.RejectedPaymentResponse;
import com.fasterxml.jackson.databind.JsonMappingException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@ControllerAdvice
public class CommonExceptionHandler {

  private static final Logger LOG = LoggerFactory.getLogger(CommonExceptionHandler.class);

  @ExceptionHandler(IdempotencyConflictException.class)
  public ResponseEntity<ErrorResponse> handleIdempotencyConflict(IdempotencyConflictException ex) {
    return ResponseEntity.status(HttpStatus.CONFLICT).body(new ErrorResponse(ex.getMessage()));
  }

  @ExceptionHandler(InvalidPaymentRequestException.class)
  public ResponseEntity<RejectedPaymentResponse> handleInvalidPayment(
      InvalidPaymentRequestException ex) {
    return ResponseEntity.badRequest().body(new RejectedPaymentResponse(
        PaymentStatus.REJECTED, ex.getMessage(), ex.getErrors()));
  }

  @ExceptionHandler({IllegalArgumentException.class,
      HttpMessageNotReadableException.class,
      MethodArgumentTypeMismatchException.class})
  public ResponseEntity<RejectedPaymentResponse> handleBadRequest(Exception ex) {
    List<FieldValidationError> errors;
    if (ex instanceof HttpMessageNotReadableException unreadableException) {
      errors = List.of(jsonError(unreadableException));
    } else if (ex instanceof MethodArgumentTypeMismatchException) {
      errors = List.of(new FieldValidationError("id", "must be a valid UUID"));
    } else {
      errors = List.of(new FieldValidationError("request", "contains invalid payment fields"));
    }
    return ResponseEntity.badRequest().body(new RejectedPaymentResponse(
        PaymentStatus.REJECTED, "Invalid payment request", errors));
  }

  private FieldValidationError jsonError(HttpMessageNotReadableException exception) {
    Throwable cause = exception.getCause();
    while (cause != null && !(cause instanceof JsonMappingException)) {
      cause = cause.getCause();
    }
    if (cause instanceof JsonMappingException mappingException && !mappingException.getPath().isEmpty()) {
      String field = mappingException.getPath().get(0).getFieldName();
      if (field != null) {
        String name = requestFieldName(field);
        String message = switch (name) {
          case "amount", "expiry_month", "expiry_year" -> "must be an integer within the 32-bit range";
          case "card_number", "currency", "cvv" -> "must be a string";
          default -> "has an invalid type or format";
        };
        return new FieldValidationError(name, message);
      }
    }
    return new FieldValidationError("request", "must contain a valid JSON payment object");
  }

  private String requestFieldName(String field) {
    return switch (field) {
      case "cardNumber", "card_number" -> "card_number";
      case "expiryMonth", "expiry_month" -> "expiry_month";
      case "expiryYear", "expiry_year" -> "expiry_year";
      case "currency", "amount", "cvv" -> field;
      default -> "request";
    };
  }

  @ExceptionHandler(org.springframework.web.server.ResponseStatusException.class)
  public ResponseEntity<ErrorResponse> handleBankFailure(
      org.springframework.web.server.ResponseStatusException ex) {
    return ResponseEntity.status(ex.getStatusCode()).body(new ErrorResponse(ex.getReason()));
  }

  @ExceptionHandler(EventProcessingException.class)
  public ResponseEntity<ErrorResponse> handleException(EventProcessingException ex) {
    LOG.error("Exception happened", ex);
    return new ResponseEntity<>(new ErrorResponse("Payment not found"),
        HttpStatus.NOT_FOUND);
  }
}
