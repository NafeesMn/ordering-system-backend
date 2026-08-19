# Bayarcash sandbox payment setup

This backend integrates Bayarcash API v3 as a real hosted payment provider while keeping the existing
`PaymentGateway` boundary. Browser redirects are informational only: a payment becomes successful only
after the backend accepts a valid, signed Bayarcash server callback.

## 1. Create sandbox credentials

Sign in to the [Bayarcash sandbox console](https://console.bayarcash-sandbox.com) and obtain:

- an API token;
- an API secret key;
- a portal key.

The token is sent as Bearer authentication. The secret key is used only for HMAC-SHA256 checksums and
must never be sent to the frontend or committed to source control. FPX channel `1` is the configured
default because Bayarcash documents FPX as the initially enabled channel.

## 2. Configure the backend

Copy the names from `.env.example` into the environment used to launch Spring Boot. At minimum, replace:

```text
PAYMENT_DEFAULT_PROVIDER=bayarcash
BAYARCASH_ENABLED=true
BAYARCASH_API_TOKEN=...
BAYARCASH_API_SECRET=...
BAYARCASH_PORTAL_KEY=...
BAYARCASH_RETURN_URL=http://localhost:5173/payment/result
BAYARCASH_CALLBACK_URL=https://your-public-host/api/v1/webhooks/payments/bayarcash
```

`BAYARCASH_CALLBACK_URL` must be a public HTTPS address that Bayarcash can reach. A localhost URL is not
reachable from the sandbox; use a trusted HTTPS tunnel for local end-to-end testing. The return URL may
point at the local frontend because it is opened by the customer's browser.

Do not put real values in `.env.example`. The local `.env` file is ignored by Git, but the variables still
need to be loaded by your IDE, shell, container runtime, or deployment platform.

## 3. Configure the frontend

The frontend needs no Bayarcash credential. Its safe display-only setting is:

```text
VITE_PAYMENT_ENVIRONMENT=sandbox
```

It calls only this backend, follows the validated hosted checkout URL, and polls the authenticated local
payment resource after the browser returns.

## Payment flow

1. `POST /api/v1/orders/{orderNumber}/payments` creates the local payment.
2. The backend signs and sends `POST /v3/payment-intents` to Bayarcash.
3. The response's `pi_*` ID and hosted URL are stored; the browser is redirected to that exact URL.
4. Bayarcash redirects the browser to `BAYARCASH_RETURN_URL?paymentId={localPaymentId}`.
5. Independently, Bayarcash posts a form-encoded callback to
   `/api/v1/webhooks/payments/bayarcash`.
6. The backend verifies the callback HMAC in constant time, resolves the stored `pi_*` intent through the
   signed merchant order number, validates MYR amount and currency, and applies the state change in one
   database transaction.

The callback transaction ID is a different `trx_*` identifier. Callback idempotency therefore uses the
stable namespaced event key `bayarcash:{transactionId}:{status}`. Repeated deliveries return HTTP 200 and
do not repeat order, inventory, history, or metric effects.

Bayarcash callback statuses map as follows:

| Bayarcash | Local outcome |
| --- | --- |
| `0` New | recorded, no state transition |
| `1` Pending | recorded, no state transition |
| `2` Failed attempt | recorded, no state transition; the same intent may later contain an approved attempt |
| `3` Success | payment successful, order payment confirmed |
| `4` Cancelled | payment cancelled, order cancelled, inventory restored |

A callback can never regress a terminal local payment. Callback audit data excludes payer name, email,
bank name, and checksum. Bayarcash refunds are intentionally reported as unsupported because the supplied
API documentation does not define a refund endpoint.

The application rejects callback bodies above 32 KiB and configures the embedded Tomcat form limit to the
same bound. Production ingress should enforce an equivalent request-size and rate limit before traffic
reaches the application.

If the create-intent HTTP result is ambiguous (for example a timeout, rate limit, server error, or unusable
success response after Bayarcash may have accepted the request), the backend returns
`PAYMENT_GATEWAY_RESULT_UNKNOWN` and preserves the pending local payment so a later signed callback can still
resolve it. It does not blindly retry a non-idempotent create call.

Only FPX channel `1` is accepted by this adapter. Other Bayarcash channels require payer telephone data that
the current ordering domain does not collect. A non-local return URL must use HTTPS. For a future production
cutover, change both `BAYARCASH_BASE_URL` and `BAYARCASH_CHECKOUT_HOST` together; the strict checkout host
allowlist intentionally rejects a mismatched environment.

## Verification

Run:

```text
mvn test
```

The unit suite verifies request fields, the documented checksum ordering, URL allowlisting, all callback
statuses, both form and JSON callback parsing, PII redaction, callback/order correlation, terminal-state
protection, and ambiguous initiation handling. The Testcontainers integration scenario additionally proves
that a signed form callback with a `trx_*` ID resolves and confirms a stored `pi_*` payment intent when
Docker is available.

Primary references:

- [Bayarcash API documentation](https://github.com/webimpian/bayarcash-api-documentation)
- [Payment intent API](https://github.com/webimpian/bayarcash-api-documentation/blob/main/payment/payment-intent.md)
- [Callback contract and status values](https://github.com/webimpian/bayarcash-api-documentation/blob/main/transaction/callback.md)
- [Payment-intent checksum](https://github.com/webimpian/bayarcash-api-documentation/blob/main/checksum/payment-intent.md)
- [Transaction-callback checksum](https://github.com/webimpian/bayarcash-api-documentation/blob/main/checksum/transaction-callback.md)
