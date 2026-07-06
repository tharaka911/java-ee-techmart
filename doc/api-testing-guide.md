# TechMart API Testing Guide

This is a practical, copy-paste guide for testing every TechMart REST API,
including authentication, the stateful cart, asynchronous order processing, and
concurrent checkout protection.

## Quick reference

The application has this fixed context root and API path:

```text
Application: http://localhost:8080/techmart
API base:    http://localhost:8080/techmart/api
```

Set the base URL once in each terminal:

```bash
BASE_URL="http://localhost:8080/techmart/api"
```

The startup seeder creates this demonstration account when the user table is
empty:

```text
Username: demo
Password: demo1234
```

Useful command-line tools:

- `curl` sends HTTP requests.
- `jq` formats JSON and extracts values.

Unit testing is documented separately in:

```text
doc/unit-testing-guide.md
```

On macOS, install `jq` if needed:

```bash
brew install jq
```

## Before testing

The application, GlassFish, and PostgreSQL must be running. Confirm that the
public catalog responds:

```bash
curl -i "$BASE_URL/products"
```

Expected result:

```text
HTTP/1.1 200 OK
Content-Type: application/json
```

If this request cannot connect, verify that GlassFish is running and TechMart is
deployed. If it returns `500`, inspect the GlassFish log and verify PostgreSQL
and the `techmart` schema.

## Authentication and cookie files

TechMart uses a normal GlassFish HTTP session, represented by a `JSESSIONID`
cookie. It does not use a bearer token.

Use a cookie file so `curl` keeps the same session between requests:

```bash
COOKIE_JAR="/tmp/techmart.cookies"
rm -f "$COOKIE_JAR"
```

For authenticated requests, use both options:

```text
-c "$COOKIE_JAR"   Save cookies returned by the server
-b "$COOKIE_JAR"   Send previously saved cookies
```

The cookie is also what connects requests to the correct stateful shopping
cart. Losing or changing the cookie means using a different session and cart.

## Endpoint summary

| Method | Path | Authentication | Purpose |
| --- | --- | --- | --- |
| `POST` | `/auth/register` | Public | Register and start a session |
| `POST` | `/auth/login` | Public | Log in and start a session |
| `GET` | `/auth/me` | Public | Inspect the current session |
| `POST` | `/auth/logout` | Required | Invalidate the current session |
| `GET` | `/products` | Public | List products and current stock |
| `POST` | `/products` | Required | Create a product |
| `GET` | `/cart` | Required | View this session's cart |
| `POST` | `/cart/items/{id}` | Required | Add a product to the cart |
| `DELETE` | `/cart/items/{id}` | Required | Remove a product from the cart |
| `DELETE` | `/cart` | Required | Clear the cart |
| `POST` | `/cart/checkout` | Required | Create and asynchronously process an order |
| `GET` | `/orders` | Required | List all orders |
| `GET` | `/monitoring` | Required | Read in-memory order metrics |
| `GET` | `/jndi` | Required | Test EJB injection and JNDI lookup |

All API responses use JSON. `OPTIONS` requests are permitted for browser
preflight handling.

## Recommended complete test flow

Run these sections in order for a complete manual test.

## JMeter quick start

A ready-to-open JMeter test plan is available at:

```text
doc/techmart-api-jmeter.jmx
```

For only the concurrent order test, open:

```text
doc/techmart-concurrent-orders-jmeter.jmx
```

For a 50-user test against one existing product, open:

```text
doc/techmart-existing-product-50-users-jmeter.jmx
```

For a 50-user test that first creates 50 new user accounts and then checks out
the same existing product, open:

```text
doc/techmart-register-50-users-existing-product-jmeter.jmx
```

For the same registered-user scenario with 500 new user accounts, open:

```text
doc/techmart-register-500-users-existing-product-jmeter.jmx
```

For the same registered-user scenario with 1500 new user accounts, open:

```text
doc/techmart-register-1500-users-existing-product-jmeter.jmx
```

For the same registered-user scenario with 5000 new user accounts, open:

```text
doc/techmart-register-5000-users-existing-product-jmeter.jmx
```

Open it from JMeter with **File > Open**, then run **TechMart API Test Plan**.
It executes this functional flow:

```text
list products -> login -> auth/me -> cart -> add item -> checkout
-> list orders -> wait four seconds -> list orders again -> monitoring
-> jndi -> logout
```

It also executes a concurrent checkout check:

```text
create one product with stock 1
-> start two separate authenticated shopper sessions
-> add that same product to both carts
-> release both checkout requests together
-> assert one checkout returns 200 and the other returns 409
```

Before running it, make sure GlassFish, PostgreSQL, and the TechMart deployment
are running. The default variables in the plan are:

| Variable | Value |
| --- | --- |
| `protocol` | `http` |
| `server` | `localhost` |
| `port` | `8080` |
| `context` | `/techmart/api` |
| `username` | `demo` |
| `password` | `demo1234` |
| `productId` | `1` |
| `quantity` | `1` |
| `concurrentUsers` | `2` |

If product `1` does not exist or is out of stock, update `productId` in
**TechMart Variables** after checking `GET /products`.

The important JMeter elements are:

- **HTTP Request Defaults**: stores `localhost`, port `8080`, and protocol
  `http` once for every request.
- **JSON Headers**: sends `Content-Type: application/json` and
  `Accept: application/json`.
- **HTTP Cookie Manager - keep JSESSIONID**: stores the GlassFish session cookie
  returned by login and sends it to later cart, checkout, orders, monitoring,
  and JNDI requests.

For the login request shown in JMeter, use:

```text
Method: POST
Path: /techmart/api/auth/login
Body Data:
{"username":"demo","password":"demo1234"}
```

Do not put username and password in the **Parameters** tab for this endpoint.
Use **Body Data**, because the API expects JSON.

After running the plan, open **View Results Tree** and inspect:

- `C01 Create One-Unit Product`: should return `201` with a new product ID.
- `C12 Concurrent Checkout`: there should be two samples, one with HTTP `200`
  and one with HTTP `409`.
- `C99 Assert One Success And One Conflict`: should be green. Its response data
  prints the final count, for example `HTTP 200 count=1, HTTP 409 count=1`.

If both `C12 Concurrent Checkout` samples return `200`, the API allowed two
orders for one stock unit and the concurrency protection is broken. If both
return `409`, check that `C01 Create One-Unit Product` succeeded and that both
`C11 Add Concurrent Product To Cart` samples used the created product ID.

For the existing-product 50-user plan, update `productId` in
**Existing Product Load Variables** before running. Choose a product that is
already in the catalog and has stock above `0`, such as the monitor, laptop, or
keyboard from `GET /products`. The plan reads the product's starting stock, then
starts 50 separate sessions. The expected checkout result is:

```text
HTTP 200 count = min(50, starting stock)
HTTP 409 count = 50 - HTTP 200 count
other errors   = 0
```

For example, if the selected product has stock `93`, all 50 checkouts should
return `200`. If it has stock `20`, then 20 should return `200` and 30 should
return `409`. The final sampler
`03A Assert Expected Success And Conflict Counts` shows the expected and actual
counts in **Response Data**.

The registered-users plan works similarly, but each JMeter thread first calls
`POST /auth/register` with a unique username and email. Registration starts a
new authenticated session, so the following cart and checkout requests use that
new user's own `JSESSIONID`. It creates real test accounts in the database. Use
a disposable development database, or clean up the generated `jmeter...` users
after the test if needed.

The 500-user version is much heavier: it creates 500 real users, 500 sessions,
500 carts, and then releases 500 checkout requests together. It uses a
30-second thread ramp-up and a 180-second synchronization timeout. If your local
GlassFish, PostgreSQL, or machine cannot handle that many threads, lower
`concurrentUsers` and also update the synchronization timer's `groupSize` to
the same number.

The 1500-user version is an intermediate stress test. It creates 1500 real
users, 1500 sessions, 1500 carts, and then releases 1500 checkout requests
together. It uses a 120-second thread ramp-up and a 600-second synchronization
timeout.

The 5000-user version is a stress test. It creates 5000 real users, 5000
sessions, 5000 carts, and then releases 5000 checkout requests together. It uses
a 300-second thread ramp-up and a 900-second synchronization timeout. Run it only
against a disposable development database and expect to tune JVM heap, GlassFish
thread pools, PostgreSQL connections, and JMeter memory before it completes
reliably.

Detailed preparation and interpretation notes are available in:

```text
doc/jmeter-5000-user-stress-test-notes.md
```

### 1. Check the current session

```bash
curl -sS "$BASE_URL/auth/me" \
  -b "$COOKIE_JAR" | jq
```

Before login:

```json
{
  "authenticated": false
}
```

### 2. Log in

```bash
curl -sS -X POST "$BASE_URL/auth/login" \
  -H 'Content-Type: application/json' \
  -d '{"username":"demo","password":"demo1234"}' \
  -c "$COOKIE_JAR" \
  -b "$COOKIE_JAR" | jq
```

Expected response:

```json
{
  "authenticated": true,
  "id": 1,
  "username": "demo",
  "email": "demo@techmart.local",
  "role": "CUSTOMER"
}
```

The exact ID can differ.

Confirm that the saved session works:

```bash
curl -sS "$BASE_URL/auth/me" \
  -b "$COOKIE_JAR" | jq
```

### 3. List products

```bash
curl -sS "$BASE_URL/products" | jq
```

Example product:

```json
{
  "id": 1,
  "name": "Laptop",
  "description": "14-inch developer laptop",
  "price": 1250.00,
  "stockQuantity": 15,
  "version": 0
}
```

Save a product ID for later commands:

```bash
PRODUCT_ID=$(curl -sS "$BASE_URL/products" | jq -r '.[0].id')
echo "$PRODUCT_ID"
```

### 4. View the empty cart

```bash
curl -sS "$BASE_URL/cart" \
  -b "$COOKIE_JAR" | jq
```

Expected response:

```json
{
  "items": [],
  "total": 0
}
```

### 5. Add an item

```bash
curl -sS -X POST \
  "$BASE_URL/cart/items/$PRODUCT_ID?quantity=2" \
  -b "$COOKIE_JAR" | jq
```

Example response:

```json
{
  "items": [
    {
      "productId": 1,
      "name": "Laptop",
      "quantity": 2,
      "unitPrice": 1250.00,
      "subtotal": 2500.00
    }
  ],
  "total": 2500.00
}
```

If `quantity` is omitted, it defaults to `1`:

```bash
curl -sS -X POST \
  "$BASE_URL/cart/items/$PRODUCT_ID" \
  -b "$COOKIE_JAR" | jq
```

Adding the same product again increases its existing quantity.

### 6. Remove an item

```bash
curl -sS -X DELETE \
  "$BASE_URL/cart/items/$PRODUCT_ID" \
  -b "$COOKIE_JAR" | jq
```

The response is the updated cart.

### 7. Clear the entire cart

```bash
curl -sS -X DELETE "$BASE_URL/cart" \
  -b "$COOKIE_JAR" | jq
```

Expected response:

```json
{
  "items": [],
  "total": 0
}
```

### 8. Add an item and check out

```bash
curl -sS -X POST \
  "$BASE_URL/cart/items/$PRODUCT_ID?quantity=1" \
  -b "$COOKIE_JAR" | jq

curl -sS -X POST "$BASE_URL/cart/checkout" \
  -c "$COOKIE_JAR" \
  -b "$COOKIE_JAR" | jq
```

Checkout returns the new order. Its initial status is normally `QUEUED`:

```json
{
  "id": 1,
  "status": "QUEUED",
  "total": 1250.00,
  "createdAt": "2026-07-06T12:00:00.000000",
  "items": [
    {
      "id": 1,
      "productId": 1,
      "productName": "Laptop",
      "quantity": 1,
      "unitPrice": 1250.00,
      "subtotal": 1250.00
    }
  ]
}
```

The exact IDs and timestamp differ. Successful checkout clears the cart.

### 9. Observe asynchronous processing

The order moves through:

```text
QUEUED -> PROCESSING -> COMPLETED
```

List orders immediately:

```bash
curl -sS "$BASE_URL/orders" \
  -b "$COOKIE_JAR" | jq
```

Wait approximately four seconds and list again:

```bash
sleep 4
curl -sS "$BASE_URL/orders" \
  -b "$COOKIE_JAR" | jq
```

The timer delay is approximately three seconds, so the order should normally be
`COMPLETED` in the second response.

### 10. Check metrics

```bash
curl -sS "$BASE_URL/monitoring" \
  -b "$COOKIE_JAR" | jq
```

Example:

```json
{
  "startedAt": "2026-07-06T11:55:00.000000",
  "ordersQueued": 1,
  "ordersCompleted": 1,
  "ordersFailed": 0
}
```

These values are in memory and reset after an application restart or
redeployment.

### 11. Test dependency injection and JNDI

```bash
curl -sS "$BASE_URL/jndi" \
  -b "$COOKIE_JAR" | jq
```

Example:

```json
{
  "recommendedApproach": "@EJB dependency injection",
  "manualJndiName": "java:module/CatalogService!org.nawwa.techmart.service.CatalogServiceLocal",
  "injectedProductCount": 3,
  "lookedUpProductCount": 3
}
```

The two counts should match.

### 12. Log out

```bash
curl -sS -X POST "$BASE_URL/auth/logout" \
  -c "$COOKIE_JAR" \
  -b "$COOKIE_JAR" | jq
```

Expected response:

```json
{
  "authenticated": false
}
```

The server invalidates the HTTP session. Protected requests using the old cookie
should then return `401`.

## Complete endpoint details

### Register

```text
POST /auth/register
Authentication: public
Success: 201 Created
```

Request:

```json
{
  "username": "alice",
  "email": "alice@example.com",
  "password": "password123"
}
```

Rules:

- username must contain at least 3 characters;
- email must contain `@`;
- password must contain at least 8 characters;
- username and email must be unique.

Test with a unique username:

```bash
UNIQUE=$(date +%s)
REGISTER_COOKIE="/tmp/techmart-register.cookies"

curl -i -X POST "$BASE_URL/auth/register" \
  -H 'Content-Type: application/json' \
  -d "{\"username\":\"user$UNIQUE\",\"email\":\"user$UNIQUE@example.com\",\"password\":\"password123\"}" \
  -c "$REGISTER_COOKIE"
```

Registration immediately authenticates the new session.

### Login

```text
POST /auth/login
Authentication: public
Success: 200 OK
Invalid credentials: 401 Unauthorized
```

Only `username` and `password` are needed. Login invalidates an existing session
before creating the new authenticated session, which changes the session ID.

### Current session

```text
GET /auth/me
Authentication: public
Success: 200 OK
```

This endpoint always returns `200`; inspect `authenticated` to determine whether
the session is logged in.

### Logout

```text
POST /auth/logout
Authentication: required
Success: 200 OK
```

### List products

```text
GET /products
Authentication: public
Success: 200 OK
```

The response disables browser caching because stock changes during checkout.

### Create a product

```text
POST /products
Authentication: required
Success: 201 Created
```

Request:

```json
{
  "name": "Concurrency Test Product",
  "description": "Temporary API test product",
  "price": 10.00,
  "stockQuantity": 1
}
```

Validation requires a nonblank name, nonnegative price, and nonnegative stock.
The current prototype requires authentication but does not enforce an admin role
for product creation.

```bash
curl -sS -X POST "$BASE_URL/products" \
  -H 'Content-Type: application/json' \
  -d '{"name":"API Test Product","description":"Created with curl","price":10.00,"stockQuantity":5}' \
  -b "$COOKIE_JAR" | jq
```

### View cart

```text
GET /cart
Authentication: required
Success: 200 OK
```

The cart belongs to the HTTP session identified by `JSESSIONID`.

### Add cart item

```text
POST /cart/items/{productId}?quantity={quantity}
Authentication: required
Success: 200 OK
```

`quantity` defaults to `1` and must be at least `1`. A missing product returns
`404`.

### Remove cart item

```text
DELETE /cart/items/{productId}
Authentication: required
Success: 200 OK
```

Removing an ID that is not in the cart leaves the cart unchanged.

### Clear cart

```text
DELETE /cart
Authentication: required
Success: 200 OK
```

### Checkout

```text
POST /cart/checkout
Authentication: required
Success: 200 OK
```

Checkout validates stock, reserves it in PostgreSQL, creates a `QUEUED` order,
and sends the order ID to JMS. Empty carts return `400`; insufficient stock
returns `409`.

### List orders

```text
GET /orders
Authentication: required
Success: 200 OK
```

Orders are returned newest first. The current prototype returns all orders, not
only orders belonging to the logged-in user.

### Monitoring

```text
GET /monitoring
Authentication: required
Success: 200 OK
```

### JNDI demonstration

```text
GET /jndi
Authentication: required
Success: 200 OK
```

## Error responses

Expected business failures use this shape:

```json
{
  "error": "Not enough stock for Laptop",
  "code": "CONFLICT"
}
```

| HTTP status | Meaning | Example |
| --- | --- | --- |
| `400 Bad Request` | Validation failed | Empty cart or quantity below 1 |
| `401 Unauthorized` | No valid authenticated session | Protected endpoint without cookie |
| `404 Not Found` | Requested record does not exist | Unknown product ID |
| `409 Conflict` | Current data prevents the operation | Insufficient stock or duplicate account |
| `500 Internal Server Error` | Unexpected failure | Database or server problem |

Unexpected failures return a safe ID:

```json
{
  "error": "An unexpected server error occurred",
  "errorId": "8b33c789-8d79-4f4e-a329-6208ca493ede"
}
```

Use `errorId` to locate the complete exception in the GlassFish server log.

### Test unauthenticated access

```bash
curl -i "$BASE_URL/cart"
```

Expected:

```text
HTTP/1.1 401 Unauthorized
```

```json
{
  "error": "Please log in to use this endpoint"
}
```

### Test invalid quantity

```bash
curl -i -X POST \
  "$BASE_URL/cart/items/$PRODUCT_ID?quantity=0" \
  -b "$COOKIE_JAR"
```

Expected: `400 Bad Request` with code `VALIDATION`.

### Test missing product

```bash
curl -i -X POST \
  "$BASE_URL/cart/items/999999999?quantity=1" \
  -b "$COOKIE_JAR"
```

Expected: `404 Not Found` with code `NOT_FOUND`.

### Test empty checkout

```bash
curl -sS -X DELETE "$BASE_URL/cart" \
  -b "$COOKIE_JAR" > /dev/null

curl -i -X POST "$BASE_URL/cart/checkout" \
  -b "$COOKIE_JAR"
```

Expected: `400 Bad Request` with code `VALIDATION`.

## Concurrent API testing

Concurrency testing should use separate HTTP sessions. Each session owns a
different stateful cart, just as two real shoppers would.

Do not use one cookie file for both shoppers:

```text
Cookie A -> Cart A
Cookie B -> Cart B
```

### Test 1: concurrent public reads

This sends 20 product requests with up to 10 running at the same time:

```bash
seq 1 20 | xargs -I{} -P10 \
  curl -sS -o /dev/null \
  -w 'request {} -> HTTP %{http_code}\n' \
  "$BASE_URL/products"
```

Every line should report `HTTP 200`.

This is a small functional concurrency check, not a performance benchmark.

### Test 2: prove that checkout prevents overselling

This test creates a product with stock `1`, prepares two separate carts, and
checks them out concurrently. Exactly one checkout should succeed.

#### Step A: create two authenticated sessions

```bash
COOKIE_A="/tmp/techmart-a.cookies"
COOKIE_B="/tmp/techmart-b.cookies"
rm -f "$COOKIE_A" "$COOKIE_B"

curl -sS -X POST "$BASE_URL/auth/login" \
  -H 'Content-Type: application/json' \
  -d '{"username":"demo","password":"demo1234"}' \
  -c "$COOKIE_A" > /dev/null

curl -sS -X POST "$BASE_URL/auth/login" \
  -H 'Content-Type: application/json' \
  -d '{"username":"demo","password":"demo1234"}' \
  -c "$COOKIE_B" > /dev/null
```

These are two sessions even though they use the same demonstration account.

#### Step B: create a one-unit product

Use a unique name to make the result easy to find:

```bash
TEST_NAME="Concurrency Test $(date +%s)"

TEST_PRODUCT_ID=$(
  curl -sS -X POST "$BASE_URL/products" \
    -H 'Content-Type: application/json' \
    -d "{\"name\":\"$TEST_NAME\",\"description\":\"One unit for concurrent checkout\",\"price\":10.00,\"stockQuantity\":1}" \
    -b "$COOKIE_A" | jq -r '.id'
)

echo "Test product ID: $TEST_PRODUCT_ID"
```

Do not continue if the printed value is empty or `null`.

#### Step C: put the same product in both carts

```bash
curl -sS -X POST \
  "$BASE_URL/cart/items/$TEST_PRODUCT_ID?quantity=1" \
  -b "$COOKIE_A" > /dev/null

curl -sS -X POST \
  "$BASE_URL/cart/items/$TEST_PRODUCT_ID?quantity=1" \
  -b "$COOKIE_B" > /dev/null
```

#### Step D: launch both checkouts together

```bash
rm -f /tmp/checkout-a.json /tmp/checkout-b.json \
      /tmp/checkout-a.status /tmp/checkout-b.status

curl -sS -X POST "$BASE_URL/cart/checkout" \
  -b "$COOKIE_A" \
  -o /tmp/checkout-a.json \
  -w '%{http_code}' > /tmp/checkout-a.status &
PID_A=$!

curl -sS -X POST "$BASE_URL/cart/checkout" \
  -b "$COOKIE_B" \
  -o /tmp/checkout-b.json \
  -w '%{http_code}' > /tmp/checkout-b.status &
PID_B=$!

wait "$PID_A"
wait "$PID_B"
```

#### Step E: inspect both results

```bash
echo "Shopper A: HTTP $(cat /tmp/checkout-a.status)"
jq . /tmp/checkout-a.json

echo "Shopper B: HTTP $(cat /tmp/checkout-b.status)"
jq . /tmp/checkout-b.json
```

Expected result, in either order:

```text
One shopper: HTTP 200 with a QUEUED order
One shopper: HTTP 409 with an insufficient-stock error
```

Why this works:

```text
Checkout A ----\
                +--> PostgreSQL row lock --> stock changes 1 -> 0
Checkout B ----/                         --> sees 0 and returns 409
```

`OrderService` loads the product with `PESSIMISTIC_WRITE`. One transaction gets
the row lock first. The other waits, then reads the updated stock and cannot
create a second order. Final stock must never become negative.

#### Step F: verify final state

```bash
curl -sS "$BASE_URL/products" |
  jq ".[] | select(.id == $TEST_PRODUCT_ID)"

curl -sS "$BASE_URL/orders" \
  -b "$COOKIE_A" |
  jq "[.[] | select(.items[].productId == $TEST_PRODUCT_ID)]"
```

Expected:

- product stock is `0`;
- exactly one order contains the test product;
- after approximately three seconds, that order becomes `COMPLETED`.

The losing shopper's cart remains populated because `CartResource` clears a cart
only after successful checkout. Clear it after the test if required:

```bash
curl -sS -X DELETE "$BASE_URL/cart" \
  -b "$COOKIE_A" > /dev/null

curl -sS -X DELETE "$BASE_URL/cart" \
  -b "$COOKIE_B" > /dev/null
```

## What concurrency test results mean

| Result | Interpretation |
| --- | --- |
| One `200`, one `409`, final stock `0` | Correct overselling protection |
| Two `200` responses | Serious concurrency bug; two orders bought one unit |
| Final stock below `0` | Serious stock-consistency bug |
| Both requests return `409` | Test setup or existing stock should be checked |
| `401` response | Cookie was not saved or sent correctly |
| `500` response | Check GlassFish logs and PostgreSQL connectivity |

This test checks correctness under two simultaneous checkouts. It does not
measure maximum throughput, latency percentiles, or sustained load. Use a tool
such as k6, JMeter, or Gatling for controlled load testing, with a separate test
database and explicit cleanup strategy.

## API data shapes

### Product

```json
{
  "id": 1,
  "name": "Laptop",
  "description": "14-inch developer laptop",
  "price": 1250.00,
  "stockQuantity": 15,
  "version": 0
}
```

### Cart

```json
{
  "items": [
    {
      "productId": 1,
      "name": "Laptop",
      "quantity": 2,
      "unitPrice": 1250.00,
      "subtotal": 2500.00
    }
  ],
  "total": 2500.00
}
```

### Purchase order

```json
{
  "id": 10,
  "status": "COMPLETED",
  "total": 1250.00,
  "createdAt": "2026-07-06T12:00:00.000000",
  "items": [
    {
      "id": 15,
      "productId": 1,
      "productName": "Laptop",
      "quantity": 1,
      "unitPrice": 1250.00,
      "subtotal": 1250.00
    }
  ]
}
```

Possible order statuses:

```text
QUEUED
PROCESSING
COMPLETED
FAILED
```

## Troubleshooting checklist

### `curl: (7) Failed to connect`

- Confirm GlassFish is running.
- Confirm TechMart is deployed.
- Confirm the port is `8080`.
- Open `http://localhost:8080/techmart/` in a browser.

### Every protected request returns `401`

- Log in again.
- Use the same cookie file for `-c` and `-b`.
- Confirm that the cookie file contains `JSESSIONID`.
- Do not reuse a cookie after logout.

```bash
grep JSESSIONID "$COOKIE_JAR"
```

### Cart unexpectedly appears empty

- Confirm every cart request sends the same cookie file.
- A different cookie file represents a different browser session and cart.
- Login replaces an old session, so log in before building the cart.

### Orders stay `QUEUED`

- Check the GlassFish log for JMS deployment or delivery failures.
- Confirm the `OrderQueue` destination was created during deployment.
- Confirm `OrderProcessorMDB` deployed successfully.

### Orders stay `PROCESSING`

- Wait at least four seconds.
- Check the GlassFish log for EJB timer failures.
- Confirm `OrderCompletionTimer` deployed successfully.

### `500` response

- Copy the returned `errorId`.
- Search the GlassFish server log for that ID.
- Verify PostgreSQL is running on `localhost:5432`.
- Verify the `techmart` database and tables exist.

## Minimal smoke-test checklist

Use this list after every deployment:

- [ ] `GET /products` returns `200` without authentication.
- [ ] `GET /cart` without a cookie returns `401`.
- [ ] Demo login returns an authenticated session.
- [ ] `GET /auth/me` recognizes the saved cookie.
- [ ] Product can be added to the cart.
- [ ] Cart contents survive another request using the same cookie.
- [ ] Checkout returns a `QUEUED` order.
- [ ] Order becomes `COMPLETED` after approximately three seconds.
- [ ] Product stock decreases by the ordered quantity.
- [ ] Metrics report queued and completed orders.
- [ ] JNDI injected and looked-up product counts match.
- [ ] Concurrent checkout allows only one purchase of a one-unit product.
