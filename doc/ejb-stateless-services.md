# Stateless EJBs in TechMart

This guide explains every Jakarta Enterprise Beans (EJB) `@Stateless` service
in TechMart, why stateless beans fit these jobs, and how GlassFish manages their
instances, threads, transactions, persistence contexts, and connections.

## Where `@Stateless` is used

TechMart contains five stateless EJBs:

| Bean | Main responsibility |
| --- | --- |
| [`CatalogService`](../src/main/java/org/nawwa/techmart/service/CatalogService.java) | Query, validate, and create products |
| [`UserService`](../src/main/java/org/nawwa/techmart/security/UserService.java) | Register users, hash passwords, and authenticate logins |
| [`OrderService`](../src/main/java/org/nawwa/techmart/service/OrderService.java) | Validate checkout, reserve stock, create orders, and send JMS messages |
| [`NotificationService`](../src/main/java/org/nawwa/techmart/service/NotificationService.java) | Run demonstration notifications asynchronously |
| [`OrderCompletionTimer`](../src/main/java/org/nawwa/techmart/service/OrderCompletionTimer.java) | Schedule and complete the demonstration order delay |

All five perform independent operations. None needs one particular bean
instance to remember a caller's previous invocation.

## What “stateless” means

```java
@Stateless
public class ExampleService {
    public Result perform(Input input) {
        // Complete one independent operation.
    }
}
```

A stateless session bean must not rely on instance fields to hold one client's
conversation between calls. Each method invocation should receive the data it
needs through parameters or load durable data from another system such as the
database.

“Stateless” does not mean that the application has no data. It means the bean
instance does not own client-specific conversational state.

```text
Request data -> stateless method -> database/JMS/result

No promise exists that the next request uses the same bean instance.
```

Injected references, loggers, and configuration may still be fields. What must
not be stored there is changing state that belongs to a particular caller.

## Instance pooling

GlassFish can create and manage a pool of interchangeable stateless bean
instances:

```text
Caller A ----\                    +--> Service instance 1
Caller B -----+--> GlassFish pool +--> Service instance 2
Caller C ----/                    +--> Service instance 3
```

When a request calls a stateless EJB, GlassFish selects an available instance,
invokes the method, and makes the instance available for later work. The later
caller may be a completely different user.

Pooling provides:

- reuse without constructing a new service for every request;
- controlled concurrency;
- bounded resource usage based on server configuration;
- scaling across many independent operations;
- container interception for transactions, security, and asynchronous work.

Application code does not create these services with `new` and must not manage
the pool itself.

## 1. `CatalogService`

```java
@Stateless(name = "CatalogService")
public class CatalogService implements CatalogServiceLocal {
```

It provides four independent product operations:

```java
List<Product> findAll();
Product find(long id);
Product create(String name, String description,
               BigDecimal price, int stockQuantity);
long count();
```

Each call gets all required input from its parameters or PostgreSQL. The service
does not remember which shopper called it previously.

It is used by:

- `ProductResource` to list and create products;
- `CartResource` to validate product IDs and read prices;
- `DataSeeder` to count and create demonstration products;
- `JndiResource` to demonstrate injection and manual JNDI lookup.

## 2. `UserService`

```java
@Stateless(name = "UserService")
public class UserService implements UserServiceLocal {
```

It validates registration details, creates password salts and hashes, persists
accounts, and verifies login attempts.

```text
Registration input -> validate -> hash password -> persist user
Login input        -> load user -> verify password -> return match/no match
```

The bean does not store the authenticated user in an instance field. Login
state belongs to the browser's HTTP session and is managed by `AuthResource`.
This separation is essential because a pooled `UserService` instance may serve
many different users.

It is used by:

- `AuthResource` for registration and authentication;
- `DataSeeder` to create the demonstration account when needed.

The service also clears temporary password arrays in `finally` blocks, reducing
how long plaintext password characters remain in memory.

## 3. `OrderService`

```java
@Stateless
public class OrderService implements OrderServiceLocal {
```

`placeOrder()` receives a complete cart snapshot as a method parameter:

```java
public PurchaseOrder placeOrder(Map<Long, Integer> cart)
```

It does not keep the shopping cart between calls. That conversational state
belongs to the stateful `ShoppingCartBean`.

The checkout operation:

```text
Receive cart snapshot
       |
       v
Lock and validate product rows
       |
       v
Deduct stock
       |
       v
Persist order with QUEUED status
       |
       v
Send order ID to JMS OrderQueue
```

`OrderService` uses a pessimistic database write lock so two simultaneous
checkouts cannot safely deduct the same final units without coordination.

It is used by:

- `CartResource` to place an order;
- `OrderResource` to list existing orders.

## 4. `NotificationService`

```java
@Stateless
public class NotificationService {

    @Asynchronous
    public void sendOrderConfirmation(long orderId) {
```

The service receives the complete input it needs—the order ID—and retains no
conversation after the method finishes.

`@Asynchronous` tells GlassFish to schedule the invocation on a
container-managed worker thread. The caller can continue without waiting for
the method to finish.

```text
OrderCompletionTimer
       |
       +--> call sendOrderConfirmation(orderId)
       |          |
       |          +--> GlassFish worker executes notification
       |
       +--> caller continues
```

The current implementation logs a demonstration message. A production version
might call an email, SMS, or event service and would need explicit retry and
delivery guarantees.

Application code must not replace `@Asynchronous` with a manually created
thread. Container-managed threads preserve the application server's control of
execution and resource limits.

## 5. `OrderCompletionTimer`

```java
@Stateless
public class OrderCompletionTimer {
```

This bean uses the EJB Timer Service:

```java
public void schedule(long orderId) {
    TimerConfig config = new TimerConfig(orderId, false);
    timerService.createSingleActionTimer(3_000, config);
}
```

GlassFish invokes the timeout callback later:

```java
@Timeout
public void complete(Timer timer) {
```

The timer carries the order ID. The bean does not depend on the same stateless
instance being used for both `schedule()` and `complete()`.

```text
schedule(orderId)
      |
      v
EJB Timer Service stores timer information
      |
      v approximately three seconds later
complete(timer) on an available bean instance
      |
      v
Load order and change PROCESSING -> COMPLETED
```

The configured timer is non-persistent and exists only to demonstrate visible
asynchronous state changes. Real order completion would normally be driven by
an external payment or fulfilment result.

## Local business interfaces

Three stateless services expose explicit `@Local` interfaces:

- [`CatalogServiceLocal`](../src/main/java/org/nawwa/techmart/service/CatalogServiceLocal.java)
- [`UserServiceLocal`](../src/main/java/org/nawwa/techmart/security/UserServiceLocal.java)
- [`OrderServiceLocal`](../src/main/java/org/nawwa/techmart/service/OrderServiceLocal.java)

For example:

```java
@Local
public interface OrderServiceLocal {
    PurchaseOrder placeOrder(Map<Long, Integer> cart);
    List<PurchaseOrder> findAll();
}
```

Callers depend on the contract instead of the implementation class:

```java
@EJB
private OrderServiceLocal orderService;
```

This allows GlassFish to inject a managed reference and apply EJB behavior
around method calls. `NotificationService` and `OrderCompletionTimer` use local
no-interface views, so their public business methods can be invoked through
managed references to the bean class.

## Dependency injection and JNDI

The normal approach in TechMart is injection:

```java
@EJB
private CatalogServiceLocal catalogService;
```

GlassFish resolves and supplies the EJB reference. `JndiResource` also
demonstrates the equivalent manual lookup:

```java
String jndiName =
        "java:module/CatalogService!"
        + "org.nawwa.techmart.service.CatalogServiceLocal";

CatalogServiceLocal catalog =
        (CatalogServiceLocal) new InitialContext().lookup(jndiName);
```

Both obtain a managed EJB reference. Injection is preferred because it is
shorter, type-oriented, and leaves naming details to the container.

## How resources are managed

### Bean instances

GlassFish creates, pools, selects, and destroys stateless bean instances.
Callers receive managed references, not ownership of instances. They must not
call constructors directly or try to close an EJB.

### Threads

GlassFish invokes methods on container-managed threads. One bean instance is not
used for overlapping invocations, but separate pooled instances can process
different requests concurrently.

Stateless bean code should therefore avoid shared mutable static data. If
application-wide mutable state is required, use an appropriately synchronized
singleton or an external store.

### Persistence contexts

`CatalogService`, `UserService`, `OrderService`, and `OrderCompletionTimer`
inject an `EntityManager`:

```java
@PersistenceContext(unitName = "techmartPU")
private EntityManager entityManager;
```

This is a container-managed persistence context. Application code uses it but
does not create or close it. JPA tracks managed entities during the applicable
transaction and synchronizes changes with PostgreSQL.

For example, after this call:

```java
Product product = entityManager.find(Product.class, id);
product.setStockQuantity(newQuantity);
```

JPA detects the managed entity change and writes it when the transaction is
flushed or committed. An extra `persist()` is not needed for an existing
managed entity.

### Database connections

The JPA provider obtains connections from the GlassFish-configured data source
as database work requires them. Connections can be returned to the pool after
use and reused by other calls.

```text
Stateless invocation
       |
       v
EntityManager / JPA
       |
       v
Data-source connection pool
       |
       v
PostgreSQL
```

The bean must not keep a JDBC connection in an instance field. An instance may
later serve a different caller, and holding a connection between calls would
waste a limited resource.

### Transactions

Stateless EJB business methods use container-managed transactions by default.
The default transaction attribute is `REQUIRED`:

- join the caller's transaction when one exists;
- otherwise, let the container start a transaction for the call;
- commit after successful completion;
- roll back for applicable failures.

This is especially important for `OrderService.placeOrder()`, where stock
changes and order persistence form one business operation. The JMS provider and
server configuration determine the exact transactional participation of message
sending, so production delivery guarantees must be verified against the
configured Jakarta Messaging resource.

Application code does not manually commit or roll back an injected,
transaction-scoped `EntityManager`.

### JMS resources

`OrderService` injects its messaging resources:

```java
@Inject
@JMSConnectionFactory("java:comp/DefaultJMSConnectionFactory")
private JMSContext jmsContext;

@Resource(lookup = "java:global/jms/OrderQueue")
private Queue orderQueue;
```

The service sends the order ID and returns. GlassFish and the JMS provider
manage the messaging infrastructure; the bean does not create a permanent
connection for each shopper.

### Timer resources

`OrderCompletionTimer` injects `TimerService`:

```java
@Resource
private TimerService timerService;
```

GlassFish owns the timer scheduler and callback threads. The bean supplies timer
information and handles the callback; it does not create a scheduler or call
`Thread.sleep()`.

## Why these beans must not remember callers

This would be incorrect in a stateless bean:

```java
@Stateless
public class BadCartService {
    private Long currentUserId;
    private Map<Long, Integer> cart;
}
```

The next invocation might belong to another user and might run on the same
pooled instance. Client data could leak or be overwritten.

Correct alternatives are:

- pass request data through method parameters;
- load durable data by ID from the database;
- use a stateful bean for a client conversation;
- use an HTTP session for web-session state;
- use a singleton only for intentionally shared application state.

## Advantages in TechMart

- **Scalability:** pooled instances can serve concurrent independent requests.
- **Clear boundaries:** product, user, order, notification, and timer logic are
  separated into focused services.
- **Transaction management:** GlassFish establishes transaction contexts.
- **Resource reuse:** persistence, connection, timer, and worker resources are
  container-managed.
- **Dependency injection:** REST resources and other EJBs receive managed
  references.
- **Testable contracts:** local interfaces define the main service operations.
- **No client-state leakage:** caller-specific state is kept outside pooled
  service instances.

## Limitations and common mistakes

- Stateless does not make code automatically thread-safe when it accesses
  mutable static fields or external shared state.
- Instance fields must not hold one caller's changing conversation.
- A method should not retain JDBC connections, request objects, or entity
  instances for use by a later invocation.
- Long-running calls can occupy pool instances and reduce throughput.
- `@Asynchronous` needs explicit failure monitoring because the original caller
  does not wait for a `void` method's result.
- Pool sizes, timeouts, JMS delivery guarantees, and database limits still need
  production configuration.
- Direct internal Java calls that bypass a managed EJB reference do not receive
  the same container interception behavior.

## Comparison with the other bean types

| Bean type | State model | Instance management | TechMart examples |
| --- | --- | --- | --- |
| `@Stateless` | No client conversation in the instance | Interchangeable pooled instances | `CatalogService`, `OrderService` |
| `@Stateful` | One client's conversation is retained | Client-associated instance | `ShoppingCartBean` |
| `@Singleton` | One intentionally shared application instance | One instance per deployment/server | `DataSeeder`, `SystemMetrics` |
| `@MessageDriven` | Processes queued messages | Container-managed message consumers | `OrderProcessorMDB` |

## Choosing `@Stateless`

Use a stateless bean when the answer to these questions is yes:

```text
Can each method call be completed from its parameters and external data?
    Yes

Can any available service instance handle the next caller?
    Yes

Should the container manage transactions, pooling, and injection?
    Yes

Then @Stateless is a strong fit.
```

Do not choose it when a particular instance must remember one shopper's cart or
when all callers must update the same in-memory counters.

## Key mental model

```text
A stateless EJB is a managed worker, not a user's storage box.

The caller supplies the job.
The bean performs one independent operation.
GlassFish chooses an available instance and manages the surrounding resources.
Durable state lives in PostgreSQL; conversational state lives elsewhere.
```

