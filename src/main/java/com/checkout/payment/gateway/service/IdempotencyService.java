package com.checkout.payment.gateway.service;

import com.checkout.payment.gateway.exception.IdempotencyConflictException;
import com.checkout.payment.gateway.exception.InvalidPaymentRequestException;
import com.checkout.payment.gateway.model.FieldValidationError;
import com.checkout.payment.gateway.model.PostPaymentRequest;
import com.checkout.payment.gateway.model.PostPaymentResponse;
import java.nio.charset.StandardCharsets;
import java.security.NoSuchAlgorithmException;
import java.security.MessageDigest;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import org.springframework.stereotype.Service;

/**
 * Guards keyed payment attempts within one running application instance.
 * Failed attempts release their keys so callers can retry.
 * Entries are lost on restart; downstream retry safety is outside this demo.
 */
@Service
public class IdempotencyService {
  private final ConcurrentHashMap<String, Entry> entries = new ConcurrentHashMap<>();
  /**
   * Atomically claims a key and executes once, or replays its completed response.
   * The caller must validate the request first and bypass this service when no key
   * was supplied. Failed executions release the key and propagate the original error.
   *
   * @param key non-null key containing 1 to 64 letters, digits, hyphens, or underscores
   * @param request previously validated payment used for payload comparison
   * @param action payment operation to execute only for a new key
   * @return newly created or previously completed masked payment response
   * @throws InvalidPaymentRequestException if the key format is invalid
   * @throws IdempotencyConflictException if the key is in progress or the payload differs
   */
  public PostPaymentResponse execute(String key, PostPaymentRequest request,
      Supplier<PostPaymentResponse> action) {
    if (key == null || !key.matches("[A-Za-z0-9_-]{1,64}")) {
      throw new InvalidPaymentRequestException(List.of(new FieldValidationError(
          "Idempotency-Key", "must contain 1 to 64 letters, digits, hyphens or underscores")));
    }
    Entry candidate = new Entry(fingerprint(request));
    Entry existing = entries.putIfAbsent(key, candidate);
    if (existing != null) {
      if (!MessageDigest.isEqual(existing.fingerprint, candidate.fingerprint)) {
        throw new IdempotencyConflictException("Idempotency key was used with a different request");
      }
      return switch (existing.state) {
        case COMPLETED -> existing.response;
        case PROCESSING -> throw new IdempotencyConflictException("Payment is still processing");
      };
    }
    try {
      PostPaymentResponse response = action.get();
      candidate.response = response;
      candidate.state = State.COMPLETED;
      return response;
    } catch (RuntimeException | Error ex) {
      entries.remove(key, candidate);
      throw ex;
    }
  }

  /**
   * Hashes all validated fields to detect payload changes without storing their raw values.
   *
   * @param request validated request whose fields cannot contain the separator
   * @return SHA-256 payload hash
   * @throws IllegalStateException if SHA-256 is unavailable
   */
  private byte[] fingerprint(PostPaymentRequest request) {
    // Validated fields cannot contain the separator. Raw PAN and CVV are not retained.
    String payload = String.join("|", request.cardNumber(), request.expiryMonth().toString(),
        request.expiryYear().toString(), request.currency(), request.amount().toString(), request.cvv());
    try {
      return MessageDigest.getInstance("SHA-256").digest(payload.getBytes(StandardCharsets.UTF_8));
    } catch (NoSuchAlgorithmException ex) {
      throw new IllegalStateException("Cannot fingerprint payment request", ex);
    }
  }

  /** Lifecycle of a reserved key while processing or available for replay. */
  private enum State {
    PROCESSING, COMPLETED
  }

  /**
   * Retains only a fingerprint and masked result.
   * The volatile state publishes the response before readers observe COMPLETED.
   */
  private static class Entry {
    private final byte[] fingerprint;
    private volatile State state = State.PROCESSING;
    private PostPaymentResponse response;

    /**
     * Creates a processing reservation.
     *
     * @param fingerprint SHA-256 hash identifying the validated request
     */
    private Entry(byte[] fingerprint) {
      this.fingerprint = fingerprint;
    }
  }
}
