# Asynchronous Order Processing and Stock Management

TechMart reserves inventory synchronously and completes order processing
asynchronously through JMS.

```text
Checkout
  -> lock product rows
  -> validate and deduct stock
  -> save the order with QUEUED status
  -> send the order ID to the JMS OrderQueue
  -> OrderProcessorMDB receives the message and sets PROCESSING
  -> schedule a non-blocking EJB timer for the demo delay
  -> timer changes the order status to COMPLETED
  -> start the asynchronous notification
```

## 1. Checkout starts from the cart

`CartResource.checkout()` takes a snapshot of the stateful shopping cart and
passes it to `OrderService.placeOrder()`. The cart is cleared only after the
service successfully creates the order.

## 2. Stock is validated and deducted

`OrderService` loads every product using a pessimistic database write lock:

```java
Product product = entityManager.find(
        Product.class,
        entry.getKey(),
        LockModeType.PESSIMISTIC_WRITE);
```

This prevents two checkout transactions from changing the same product stock at
the same time. The service then verifies that enough units are available and
deducts the ordered quantity:

```java
product.setStockQuantity(product.getStockQuantity() - quantity);
```

For example:

```text
Current stock:  10
Order quantity:  3
Remaining stock: 7
```

The product is already managed by JPA, so an explicit `persist()` call is not
required. JPA writes the changed stock quantity to PostgreSQL when the transaction
commits. If validation fails, the transaction rolls back and stock is unchanged.

Stock reservation must happen during checkout rather than later in the MDB.
Delaying it until asynchronous processing could allow several customers to buy
the same final units and cause overselling.

## 3. The order is saved and queued

A new `PurchaseOrder` starts with the `QUEUED` status. Its items and total are
recorded, and JPA saves it in PostgreSQL. Once an ID is available, `OrderService`
sends only that order ID to the JMS queue:

```java
entityManager.persist(order);
entityManager.flush();
jmsContext.createProducer().send(orderQueue, order.getId().toString());
```

Sending only the ID keeps the message small. The MDB can load the current order
data directly from PostgreSQL.

## 4. The MDB processes the order asynchronously

`OrderProcessorMDB` listens to `java:global/jms/OrderQueue`. GlassFish invokes
its `onMessage()` method on a container-managed thread. The MDB changes the order
to `PROCESSING` and schedules a container timer:

```java
order.setStatus(OrderStatus.PROCESSING);
completionTimer.schedule(orderId);
```

The browser does not execute this work directly. It receives the queued order
while GlassFish independently delivers the JMS message to the MDB. If message
processing throws an exception, the transaction rolls back and the JMS provider
can apply its redelivery policy.

The code deliberately does not call `Thread.sleep()`. Sleeping inside an MDB
would waste a worker thread and reduce throughput. `OrderCompletionTimer` uses
GlassFish's EJB Timer Service to invoke a callback approximately three seconds
later. That callback changes `PROCESSING` to `COMPLETED`.

## 5. Notification work is also asynchronous

After the timer completes the order, it calls
`NotificationService.sendOrderConfirmation()`. The method has `@Asynchronous`,
so GlassFish runs it using another container-managed worker thread instead of
blocking the timer callback.

## Showing asynchronous progress in the UI

The browser polls the order endpoint every 500 milliseconds for a short period.
While the database status is `QUEUED` or `PROCESSING`, the order table displays a
loading spinner. After the three-second EJB timer callback commits, polling sees
`COMPLETED` and removes the spinner.

This fixed delay exists only to make the asynchronous lifecycle visible for the
assignment demonstration. A real application would update the order in response
to payment, warehouse, or shipping results rather than an artificial timeout.

## Main implementation files

- `src/main/java/org/nawwa/techmart/web/CartResource.java`
- `src/main/java/org/nawwa/techmart/service/OrderService.java`
- `src/main/java/org/nawwa/techmart/model/PurchaseOrder.java`
- `src/main/java/org/nawwa/techmart/model/OrderItem.java`
- `src/main/java/org/nawwa/techmart/messaging/OrderProcessorMDB.java`
- `src/main/java/org/nawwa/techmart/service/OrderCompletionTimer.java`
- `src/main/java/org/nawwa/techmart/service/NotificationService.java`
