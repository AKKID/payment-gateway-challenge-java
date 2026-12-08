# Payment gateway

A Java 17 / Spring Boot take-home implementation that processes card payments
through a bank simulator and retrieves previously processed payment details.
It validates requests before contacting the bank and stores only masked payment
records in a concurrent in-memory repository.

For reviewers: the demo uses HTTP calls to the supplied simulator, not a real
acquiring bank. Automated tests mock the bank client or transport. Storage and
optional idempotency are local to one running instance and reset on restart.
No authentication, durable database, automatic bank retries, or rate limiting
is implemented.

Start with the [design walkthrough](DESIGN_DECISIONS.md), try the
[HTTP demo requests](src/client/payment-gateway.http), or explore
[Swagger UI](http://localhost:8090/swagger-ui/index.html) while the gateway is running.

## Requirements
- JDK 17
- Docker

## Template structure

src/ - A skeleton SpringBoot Application

test/ - Some simple JUnit tests

imposters/ - contains the bank simulator configuration. Don't change this

.editorconfig - don't change this. It ensures a consistent set of rules for submissions when reformatting code

docker-compose.yml - configures the bank simulator


## API Documentation
For documentation openAPI is included, and it can be found under the following url: **http://localhost:8090/swagger-ui/index.html**

**Feel free to change the structure of the solution, use a different library etc.**
## API response status codes

This table covers the payment endpoints. HTTP success means the gateway handled
the request successfully; the payment's `status` tells you whether the bank
authorized or declined it.

| HTTP code | Endpoint | When returned | Response |
|---|---|---|---|
| **200 OK** | GET /payment/{id} | Payment found | Masked payment details with Authorized or Declined status |
| **201 Created** | POST /payment | Bank authorized the payment | New UUID and masked details with status Authorized |
| **201 Created** | POST /payment | Bank declined the payment | New UUID and masked details with status Declined |
| **201 Created** | POST /payment | Completed duplicate with the same key and payload | Original payment ID and body, without another bank call |
| **400 Bad Request** | POST /payment | Missing/invalid fields, wrong JSON types, malformed body, or invalid supplied Idempotency-Key | Rejected status, message, and field-level errors |
| **400 Bad Request** | GET /payment/{id} | ID is not a valid UUID | Rejected status and an id field error |
| **404 Not Found** | GET /payment/{id} | Valid UUID has no stored payment | Message: Payment not found |
| **409 Conflict** | POST /payment | Same key is still processing | Message: Payment is still processing |
| **409 Conflict** | POST /payment | Existing key reused with a different valid payload | Message: Idempotency key was used with a different request |
| **503 Service Unavailable** | POST /payment | Bank HTTP error, transport failure, timeout, or invalid response | Bank unavailable; demo releases the key so the caller can retry |
| **405 Method Not Allowed** | Payment routes | Unsupported HTTP method | Spring MVC's default error response |
| **406 Not Acceptable** | Payment routes | Requested Accept type cannot be produced | Spring MVC's default response |
| **415 Unsupported Media Type** | POST /payment | Request Content-Type cannot be consumed | Spring MVC's default error response |
| **500 Internal Server Error** | Payment routes | Unexpected, unhandled application failure | Spring Boot's default error response |

The last four rows are framework-level behavior rather than custom payment
responses. HTTP 429 is not currently returned by an application rate limiter.

For this demo, Bank unavailable responses release the idempotency key so a caller
can retry with the same key. Each submission makes at most one bank attempt.
Production retry safety and uncertain bank outcomes are discussed in
[the design walkthrough](DESIGN_DECISIONS.md#35-achieved-scope-and-future-work).

## Implemented API

Start the simulator with `docker-compose up`, then run `./gradlew bootRun` with JDK 17.
The gateway listens on port 8090. Run all tests with `./gradlew test`.
The bank URL defaults to http://localhost:8080/payments and can be overridden with
`bank.payments-url` (environment variable `BANK_PAYMENTS_URL`).

POST /payment accepts an optional `Idempotency-Key` header containing 1–64
letters, digits, hyphens, or underscores (a UUID is recommended). Reuse that key
when retrying the same logical payment. Without the header, every submission is
a new payment attempt. The HTTP client file includes both examples.

POST /payment accepts:
```json
{
  "card_number": "2222405343248877",
  "expiry_month": 12,
  "expiry_year": 2099,
  "currency": "GBP",
  "amount": 100,
  "cvv": "123"
}
```

A successful bank call returns HTTP 201 with an ID, status (Authorized or Declined),
cardNumberLastFour, expiryMonth, expiryYear, currency, and amount.
GET /payment/{id} returns that same representation with HTTP 200, or HTTP 404
for an unknown ID. Last four digits are strings so leading zeroes survive.

Invalid requests return HTTP 400 with status Rejected and an errors list containing
field names and actionable messages. Field names use the request's JSON names.
Expired cards report expiry_date because the month and year are validated together.
Submitted values are never included in errors. For example:
```json
{
  "status": "Rejected",
  "message": "Invalid payment request",
  "errors": [
    {"field": "currency", "message": "must be one of USD, GBP, EUR"},
    {"field": "cvv", "message": "is required"}
  ]
}
```
Validation happens before contacting the bank. Bank errors, timeouts, and invalid
bank responses return HTTP 503; these requests are not stored. Automatic bank
retries are disabled.

When a key is supplied, completed duplicates return the original HTTP 201 response and payment ID without
calling the bank. Concurrent duplicates and key reuse with a different valid
payload return HTTP 409. Invalid requests do not reserve their keys. Failed
executions release their keys so callers can retry; completed responses remain
available for replay. Handling uncertain bank outcomes is deferred to future work.

Idempotency is in memory, scoped to this single application instance, and retained
until restart with no expiry or eviction. Restarting loses protection. There is no
merchant authentication or cross-instance protection; production requires shared,
durable storage and merchant-scoped keys. Entries grow with unique keys.

## Design decisions

See [Design decisions](DESIGN_DECISIONS.md) for validation rules and assumptions,
strict typing, currency and expiry choices, masking, storage, bank integration,
retry policy, metrics, testing, and implementation limits.
