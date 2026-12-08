# Payment gateway

## 1. Introduction

This project is a small synchronous payment gateway. A merchant submits card
details, receives an Authorized, Declined, or Rejected outcome, and can retrieve
a previously processed payment using its gateway-generated ID.

| Observation | Current implementation |
|---|---|
| Application | Java 17 and Spring Boot, gateway on port 8090 |
| Storage | A concurrent in-memory repository, not a database server |
| Bank integration | A real HTTP call to the supplied bank simulator on port 8080 |
| Test isolation | BankClient or its HTTP transport is mocked in automated tests |
| Sensitive data | Only masked payment details are stored and returned |
| Scope | Original processing and retrieval requirements, plus optional idempotency and metrics |

The bank simulator is not a real acquiring bank. It authorizes odd-ending cards,
declines even-ending cards, and returns 503 for cards ending in zero.
Payment records and idempotency entries disappear when the gateway restarts.

**Opening point:** keep the payment flow small and readable, validate before
calling the bank, and make failures explicit. No database, queue, automatic bank
retry, or distributed locking is introduced for this exercise.

For a quick contract overview, show the
[API response status table](README.md#api-response-status-codes). It distinguishes
successful HTTP processing from the Authorized/Declined payment decision, and
lists validation, conflict, and bank-failure responses.

## 2. Sequence diagram and components


```mermaid
sequenceDiagram
    autonumber
    actor Merchant
    participant Gateway
    participant Validator
    participant Keys as Idempotency store
    participant Bank as Bank simulator
    participant Payments as Payment repository

    Merchant->>Gateway: POST /payment + optional Idempotency-Key
    Note over Gateway: Strict JSON types required - wrong types return 400
    Gateway->>Validator: Validate fields and expiry
    alt Invalid payment fields
        Validator-->>Gateway: Field validation errors
        Gateway-->>Merchant: 400 Rejected + field details
        Note over Gateway,Bank: No key reservation or bank call
    else Valid request
        Validator-->>Gateway: Valid
        opt Idempotency key supplied
            Gateway->>Keys: Atomically reserve key and request fingerprint
            Keys-->>Gateway: New reservation: PROCESSING
        end
        Gateway->>Bank: POST /payments with typed bank payload
        Note over Gateway,Bank: Measure bank duration without automatic retry
        alt Valid bank decision
            Bank-->>Gateway: authorized = true or false
            Gateway->>Payments: Save UUID, status, last four digits and payment details
            Payments-->>Gateway: Saved
            opt Key was reserved
                Gateway->>Keys: Retain masked response and mark COMPLETED
            end
            Gateway-->>Merchant: 201 Authorized or Declined + payment ID
        else Bank error, timeout or invalid response
            Bank-->>Gateway: Failure or no usable response
            opt Key was reserved
                Gateway->>Keys: Release key so a later submission can retry
            end
            Gateway-->>Merchant: 503 Bank unavailable
            Note over Gateway,Payments: No Authorized or Declined payment record
        end
    end
```

For GET /payment/{id}, the gateway reads the repository without calling the bank.
An existing record returns HTTP 200; an unknown ID returns HTTP 404.
Authorized and Declined creations both return HTTP 201 because both create
a retrievable record of the bank decision.

Use these source files to connect the diagram to the code:

| Component | Role | Navigate to |
|---|---|---|
| Controller | Routes and optional Idempotency-Key header | [PaymentGatewayController.java](src/main/java/com/checkout/payment/gateway/controller/PaymentGatewayController.java) |
| Service | Coordinates validation, authorization, masking, storage and retrieval | [PaymentGatewayService.java](src/main/java/com/checkout/payment/gateway/service/PaymentGatewayService.java) |
| Bank adapter | Typed simulator payload and safe failure mapping | [BankClient.java](src/main/java/com/checkout/payment/gateway/service/BankClient.java) |
| Repository | Concurrent in-memory payment records | [PaymentsRepository.java](src/main/java/com/checkout/payment/gateway/repository/PaymentsRepository.java) |

## 3. Implementation walkthrough

Navigate to the linked source files rather than explaining line-by-line details
in this document.

### 3.1 Validation

**Talking points:** required fields, explicit JSON types, useful field errors,
and expiry checked before the bank call.

- [PostPaymentRequest.java](src/main/java/com/checkout/payment/gateway/model/PostPaymentRequest.java): typed fields and Jakarta constraints.
- [PaymentRequestValidator.java](src/main/java/com/checkout/payment/gateway/service/PaymentRequestValidator.java): collected errors and combined expiry checks.
- [ApplicationConfiguration.java](src/main/java/com/checkout/payment/gateway/configuration/ApplicationConfiguration.java): strict JSON conversion and injectable UTC clock.

Key assumptions: USD/GBP/EUR only, as the requirement permits no more than three
currency codes. Cards remain valid through their expiry month. Amount is a
32-bit integer in minor units; zero and negative values are accepted because the
requirements do not impose positivity. PAN and CVV are strings to preserve zeroes.

### 3.2 Exception handling

**Talking points:** distinguish bad input, bank decisions, missing records, and
uncertain bank outcomes. Never echo card details or raw bank error bodies.

- [CommonExceptionHandler.java](src/main/java/com/checkout/payment/gateway/exception/CommonExceptionHandler.java): HTTP mappings and safe response bodies.
- [InvalidPaymentRequestException.java](src/main/java/com/checkout/payment/gateway/exception/InvalidPaymentRequestException.java): typed field errors.
- [BankClient.java](src/main/java/com/checkout/payment/gateway/service/BankClient.java): bank failures become HTTP 503.

| Situation | API response |
|---|---|
| Invalid fields or JSON types | 400, Rejected, field-specific errors |
| Unknown payment ID | 404, Payment not found |
| Conflicting idempotency request | 409, explanatory message |
| Bank error, timeout or invalid response | 503, Bank unavailable |

Each submission makes one bank attempt. A bank-unavailable 503 allows another
submission with the same key under the demo rule in section 3.3. Ten-second
connection and read timeouts bound individual transport waits, not the overall
payment duration.

### 3.3 Optional idempotency

**Talking points:** protect merchant retries without changing the body-only API
contract. Validate first, reserve atomically, replay completed responses, and allow
the caller to retry a bank-unavailable failure.

- [IdempotencyService.java](src/main/java/com/checkout/payment/gateway/service/IdempotencyService.java): reservation, SHA-256 payload comparison and replay.
- [IdempotencyServiceTest.java](src/test/java/com/checkout/payment/gateway/service/IdempotencyServiceTest.java): concurrent duplicates and failure cases.

| Same key and validated payload | Behavior |
|---|---|
| New key | Execute once |
| PROCESSING | HTTP 409 |
| COMPLETED | Replay original HTTP 201, payment ID and body |
| Failed execution | Release the key so a later submission can try again |

Changed valid payload under the same key returns 409. The payload hash detects
changes; it is not encryption. Only the hash and masked response are retained.
Without a key, each submission is independent.

Demo retry rule: any failed execution releases the reservation and propagates
the original error. The next submission with the same key can try again.
Once an attempt succeeds, duplicates replay it. The implementation has only
PROCESSING and COMPLETED states. Each submission makes one attempt; there is no
automatic retry loop or uncertain-outcome recovery logic.

Boundaries: one application instance, application-wide keys, no expiry or capacity
limit, and no restart protection. Retry safety is deliberately simplified for the
demo and does not guarantee exactly-once bank execution.

### 3.4 Test style

**Talking points:** behavior-oriented names, visible Given / When / Then, and
deterministic tests without a running simulator.

- [PaymentRequestValidatorTest.java](src/test/java/com/checkout/payment/gateway/service/PaymentRequestValidatorTest.java): fixed-clock expiry and field boundaries.
- [BankClientTest.java](src/test/java/com/checkout/payment/gateway/service/BankClientTest.java): wire format and transport failures.
- [PaymentGatewayServiceTest.java](src/test/java/com/checkout/payment/gateway/service/PaymentGatewayServiceTest.java): orchestration, masking and storage.
- [PaymentIdempotencyHttpTest.java](src/test/java/com/checkout/payment/gateway/controller/PaymentIdempotencyHttpTest.java): replay and optional-header behavior.
- [PaymentMetricsHttpTest.java](src/test/java/com/checkout/payment/gateway/metrics/PaymentMetricsHttpTest.java): metrics exposure.

Tests use test_{{scenario}}_{{outcome}} and Given / When / Then comments.
Parameterized cases cover input combinations; latches coordinate concurrent
requests without sleeps. Production classes have Javadocs; test methods rely on
their names and Given / When / Then structure.

### 3.5 Achieved scope and future work

Implemented now: core payment flow, strict validation, safe errors, masking,
optional in-memory idempotency, and HTTP/bank timing with Prometheus export.

Future work is driven by requirements rather than added to the exercise:

| Future requirement | Next step |
|---|---|
| Multiple merchants | Authentication, ownership checks and merchant-scoped keys |
| Restart-safe or multi-instance operation | Shared durable payment/idempotency storage with retention and capacity policies |
| Recover uncertain outcomes | Bank lookup or verified asynchronous notifications |
| Refine the demo retry rule | Separate safe transient failures from uncertain outcomes, use bank idempotency or reconciliation, and define backoff and an overall deadline |
| Protect throughput | Rate limiting with 429 and Retry-After, distinct from duplicate-request 409 |
| Operational history | External metrics storage/dashboard and, if needed, request tracing |
| Production card processing | Tokenization, secure transport, access controls and compliance review |

## 4. Live demo

Start the simulator with `docker-compose up` and the gateway with
`./gradlew bootRun` using JDK 17. Open
[payment-gateway.http](src/client/payment-gateway.http) and execute from the top.

| HTTP file section | What to show |
|---|---|
| 4.1 Basic flow | Authorized payment, captured ID, retrieval, and a declined payment |
| 4.2 Validation | Unsupported currency, missing fields, strict amount type, and expiry |
| 4.3 Exception handling | Unknown payment and simulator bank failure |
| 4.4 Idempotency | Create, replay, payload conflict, retry after bank failure, and no-key behavior |
| 4.5 Verification and metrics | Test command, HTTP latency, bank latency and Prometheus export |

The first request initializes demo keys and saves the payment ID. Run it again
to start a fresh keyed demo. Each request includes its expected status and response
shape as comments. Concurrent in-progress duplicates are demonstrated in the
tests, rather than relying on manually sending overlapping requests.

For latency, compare HTTP timing with bank-call timing. Counts and durations
include failed calls; a replay adds no bank-call sample. Metrics live in memory,
reset on restart, and describe aggregate behavior rather than individual traces.
No Prometheus server or dashboard is bundled.

Finish with `./gradlew test` to show automated verification. Full startup and
operational instructions remain in [README.md](README.md).
