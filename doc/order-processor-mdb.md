# Understanding `OrderProcessorMDB`

This guide explains how TechMart uses a Jakarta EE **Message-Driven Bean
(MDB)** to process orders in the background.

Source file:
[`OrderProcessorMDB.java`](../src/main/java/org/nawwa/techmart/messaging/OrderProcessorMDB.java)

## What is a Message-Driven Bean?

A Message-Driven Bean is a Java class that waits for messages and processes
them asynchronously. It is useful when a request should finish quickly while
other work continues in the background.

In TechMart, the message means:

> Start processing the order with this ID.

GlassFish creates and manages the MDB. Application code does not create an MDB
with `new`, and it does not call `onMessage()` directly.

## Order-processing flow

```text
Customer checks out
        |
        v
OrderService saves the order as QUEUED
        |
        v
OrderService sends the order ID to OrderQueue
        |
        v
GlassFish delivers the message to OrderProcessorMDB
        |
        v
OrderProcessorMDB changes the status to PROCESSING
        |
        v
OrderCompletionTimer waits without blocking the MDB
        |
        v
OrderCompletionTimer changes the status to COMPLETED
```

The status normally moves through these values:

```text
QUEUED -> PROCESSING -> COMPLETED
```

## 1. Declaring the MDB

```java
@MessageDriven(activationConfig = {
        @ActivationConfigProperty(
                propertyName = "destinationLookup",
                propertyValue = "java:global/jms/OrderQueue"),
        @ActivationConfigProperty(
                propertyName = "destinationType",
                propertyValue = "jakarta.jms.Queue")
})
public class OrderProcessorMDB implements MessageListener {
```

`@MessageDriven` tells GlassFish to manage this class as a JMS message
consumer.

The activation configuration has two important settings:

| Setting | Meaning |
| --- | --- |
| `destinationLookup` | The JNDI name of the queue that the MDB listens to |
| `destinationType` | The destination is a JMS queue |

The queue is declared in
[`TechMartApplication.java`](../src/main/java/org/nawwa/techmart/config/TechMartApplication.java).

A **queue** stores messages until they can be processed. Each message is
normally handled by one consumer.

## 2. Receiving a message

The class implements `MessageListener`, which requires the `onMessage()`
method:

```java
@Override
public void onMessage(Message message) {
    // Process the delivered message.
}
```

GlassFish calls this method automatically when it delivers a message from
`OrderQueue`.

The order message is created in
[`OrderService.java`](../src/main/java/org/nawwa/techmart/service/OrderService.java):

```java
jmsContext.createProducer().send(orderQueue, order.getId().toString());
```

The two sides of the messaging flow are therefore:

| Role | Class | Responsibility |
| --- | --- | --- |
| Producer | `OrderService` | Sends an order ID to the queue |
| Consumer | `OrderProcessorMDB` | Receives the ID and starts processing |

For an order whose ID is `42`, the message body contains the string `"42"`.

## 3. Injected objects

GlassFish supplies the objects needed by the MDB:

```java
@PersistenceContext(unitName = "techmartPU")
private EntityManager entityManager;

@EJB
private OrderCompletionTimer completionTimer;

@EJB
private SystemMetrics metrics;
```

Their responsibilities are:

| Object | Responsibility |
| --- | --- |
| `entityManager` | Reads and updates orders in PostgreSQL through JPA |
| `completionTimer` | Schedules the order to finish later |
| `metrics` | Records application-level failure statistics |

This is called **dependency injection**. The application server creates and
injects the managed objects, so the class does not construct them itself.

## 4. Reading the order ID

```java
long orderId = Long.parseLong(message.getBody(String.class));
```

This statement performs two steps:

1. `message.getBody(String.class)` reads the message body as text.
2. `Long.parseLong(...)` converts that text into a number.

For example:

```text
Message body: "42"
Order ID:     42
```

An invalid value such as `"ABC"` causes a `NumberFormatException`, which is
handled by the method's `catch` block.

## 5. Loading the order

```java
PurchaseOrder order = entityManager.find(PurchaseOrder.class, orderId);
```

`EntityManager.find()` asks JPA to find the `PurchaseOrder` whose primary key
matches `orderId`. Conceptually, it is similar to:

```sql
SELECT * FROM purchase_orders WHERE id = 42;
```

If no matching order exists, `find()` returns `null`:

```java
if (order == null) {
    throw new IllegalArgumentException("Order " + orderId + " does not exist");
}
```

Throwing an exception prevents the invalid message from being treated as
successfully processed.

## 6. Changing the status

```java
order.setStatus(OrderStatus.PROCESSING);
```

The order loaded by `EntityManager` is a **managed JPA entity**. JPA detects
the status change and updates the database when the transaction commits. An
extra `entityManager.persist(order)` call is not needed here.

At this point, the state changes from:

```text
QUEUED -> PROCESSING
```

## 7. Scheduling completion

```java
completionTimer.schedule(orderId);
```

The demo uses
[`OrderCompletionTimer.java`](../src/main/java/org/nawwa/techmart/service/OrderCompletionTimer.java)
to finish the order approximately three seconds later. The timer eventually
changes the state from `PROCESSING` to `COMPLETED`.

The MDB does not use `Thread.sleep()`. Sleeping would occupy a GlassFish worker
thread while it does no useful work. A container-managed timer lets the MDB
return immediately so that its worker can process another message.

In a production system, the timer would usually be replaced by real payment,
warehouse, or delivery processing.

## 8. Logging successful processing

```java
LOGGER.info(() -> "JMS started processing order " + orderId);
```

This records a successful start in the GlassFish server log. The lambda delays
building the final log message until the logger needs it.

## 9. Handling failures

```java
catch (JMSException | RuntimeException exception) {
    metrics.orderFailed();
    LOGGER.log(Level.SEVERE, "Could not process JMS order message", exception);
    throw new IllegalStateException(exception);
}
```

If message reading, ID conversion, database access, or scheduling fails, the MDB:

1. Increments the failed-order metric.
2. Writes the exception to the server log.
3. Rethrows an exception to report that message processing failed.

Rethrowing matters because the JMS provider can then apply its configured
redelivery policy. It may deliver the message again instead of silently losing
the work.

## Why use JMS and an MDB?

Without asynchronous messaging, checkout could remain open while every part of
order processing runs:

```text
HTTP request -> save -> payment -> shipping -> response
```

With JMS, checkout only needs to save and queue the order before responding:

```text
HTTP request -> save -> queue -> quick response
                              |
                              v
                    background processing
```

This design provides three main benefits:

- **Faster responses:** the customer does not wait for background processing.
- **Load buffering:** the queue holds work when many orders arrive together.
- **Failure recovery:** failed message delivery can be retried according to the
  JMS provider's configuration.

## Key terms

| Term | Simple meaning |
| --- | --- |
| MDB | A server-managed Java class that consumes messages |
| JMS | Jakarta Messaging, the API used to send and receive messages |
| Queue | A destination that holds messages for consumers |
| Producer | Code that sends a message |
| Consumer | Code that receives a message |
| JPA | The API used to map Java objects to database records |
| Dependency injection | The server supplies an object that a class needs |
| Redelivery | The JMS provider sends a failed message again |

## Short mental model

Think of the queue as a mailbox:

- `OrderService` puts an order ID into the mailbox.
- `OrderProcessorMDB` watches the mailbox.
- GlassFish gives each message to the MDB.
- The MDB loads the order and starts its background processing.

