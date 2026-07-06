# TechMart Jakarta EE Prototype

This is a deliberately small e-commerce application demonstrating traditional
enterprise Java features on Eclipse GlassFish 7.

## Architecture

```text
Browser
   |
   v
JAX-RS resources
   |-- AuthResource          HTTP session -> PostgreSQL app_users
   |-- CatalogService       @Stateless  -> PostgreSQL/JPA
   |-- ShoppingCartBean     @Stateful   -> one cart per browser session
   |-- SystemMetrics        @Singleton  -> shared counters
   |
   `-- OrderService         @Stateless
           |-- reserves inventory in PostgreSQL
           `-- sends order ID to JMS OrderQueue
                              |
                              v
                       OrderProcessorMDB
                              |
                              `-- NotificationService @Asynchronous
```

## What JMS is doing

JMS is the Jakarta Messaging API. A **queue** is a durable waiting line between
a producer and a consumer:

1. `OrderService` is the producer. It stores the order and sends its ID.
2. GlassFish's built-in JMS broker keeps that message in `OrderQueue`.
3. `OrderProcessorMDB` is the consumer. GlassFish calls its `onMessage` method.
4. If processing fails, throwing an exception lets the broker redeliver according
   to its configured policy.

The browser does not wait for payment, shipping, or notification work. This
improves response time and allows multiple MDB instances to process queued work.

This project declares the queue with `@JMSDestinationDefinition`, so there is no
manual queue command. GlassFish supplies both the JMS broker and the default JMS
connection factory. RabbitMQ and Kafka are not required.

## Prerequisites

- Java 21
- Eclipse GlassFish 7.1
- PostgreSQL on `localhost:5432`
- PostgreSQL user/password: `postgres` / `postgres`
- Maven Wrapper included in this repository

## 1. Create the database

Run this once:

```bash
PGPASSWORD=postgres psql -h localhost -p 5432 -U postgres -c "CREATE DATABASE techmart;"
```

If the database already exists, PostgreSQL will report that fact. Create or
verify the application tables by running the idempotent schema script:

```bash
PGPASSWORD=postgres psql -h localhost -p 5432 -U postgres -d techmart \
  -f database/schema.sql
```

The schema is managed outside JPA so repeated GlassFish deployments do not try
to recreate existing unique and foreign-key constraints.

Ensure the application user owns the database and can create tables in the
`public` schema:

```bash
PGPASSWORD=postgres psql -h localhost -p 5432 -U postgres -d postgres \
  -c "ALTER DATABASE techmart OWNER TO postgres;"

PGPASSWORD=postgres psql -h localhost -p 5432 -U postgres -d techmart \
  -c "ALTER SCHEMA public OWNER TO postgres; GRANT ALL ON SCHEMA public TO postgres;"
```

The local credentials are intentionally visible for assignment simplicity. In a
production system, define the data source in GlassFish and store its password in
a secret manager or credential alias.

## 2. Build

```bash
./mvnw clean package
```

The deployable file is `target/nawwa-ejb-emart-1.0-SNAPSHOT.war`.

## 3. Deploy

Use the existing IntelliJ GlassFish run configuration, or deploy from a terminal:

```bash
/path/to/glassfish7/bin/asadmin deploy --force target/nawwa-ejb-emart-1.0-SNAPSHOT.war
```

Open <http://localhost:8080/techmart/>.

## Login and endpoint protection

The startup seeder creates this local demonstration user only when `app_users`
is empty:

```text
username: demo
password: demo1234
```

Passwords are stored as salted PBKDF2 hashes, never as plain text. Registration
and login create a normal GlassFish `JSESSIONID` HTTP session.

Public API endpoints:

- `POST /api/auth/register`
- `POST /api/auth/login`
- `GET /api/auth/me`
- `GET /api/products`

Every other API endpoint requires an authenticated session. Static files and the
product catalog remain visible to guests.

Expected business errors use consistent JSON responses:

```json
{
  "error": "Not enough stock for Laptop",
  "code": "CONFLICT"
}
```

Validation errors return HTTP `400`, missing records return `404`, inventory or
duplicate-registration conflicts return `409`, and unauthenticated requests return
`401`. Unexpected errors return `500` with a safe error ID while their full stack
trace is retained in the GlassFish log.

## Useful API checks

```bash
curl http://localhost:8080/techmart/api/products
curl -X POST http://localhost:8080/techmart/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"demo","password":"demo1234"}' \
  -c cookies.txt
curl http://localhost:8080/techmart/api/jndi -b cookies.txt
curl http://localhost:8080/techmart/api/monitoring -b cookies.txt
curl -X POST "http://localhost:8080/techmart/api/cart/items/1?quantity=1" -b cookies.txt
curl -X POST http://localhost:8080/techmart/api/cart/checkout -c cookies.txt -b cookies.txt
curl http://localhost:8080/techmart/api/orders -b cookies.txt
```

The cookie file is important because the stateful cart belongs to one HTTP session.

## Enterprise features demonstrated

- **Stateless EJB:** pooled catalog and order operations.
- **Stateful EJB:** shopping-cart state across requests.
- **Singleton EJB:** one shared metrics component with container locks.
- **JNDI and DI:** `/api/jndi` compares `@EJB` injection with manual lookup.
- **JPA:** products, orders, order items, and transactional inventory locking.
- **Authentication:** PBKDF2 password hashes and container-managed HTTP sessions.
- **JMS and MDB:** asynchronous order processing through `OrderQueue`.
- **Asynchronous EJB:** notification work uses a container-managed worker thread.
- **Optimistic/pessimistic locking:** versioned products and locked checkout rows
  prevent lost updates and overselling.

## Production limitations to discuss in the report

- Payment, email, and shipping integrations are simulated.
- The session login is intentionally small. Production also needs HTTPS, CSRF
  protection, account verification, password reset, rate limiting, audit logs,
  stronger authorization roles, and external secret configuration.
- Metrics are in memory; production should export MicroProfile/OpenTelemetry metrics.
- The prototype is one GlassFish instance. Production needs clustered instances,
  replicated sessions, a highly available database, health checks, and load balancing.
- A real order pipeline needs idempotency, a dead-letter queue, retry limits, and an
  outbox pattern to guarantee coordination between database commits and messages.
