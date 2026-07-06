# Stateful EJB and the Shopping Cart

This guide explains where TechMart uses a Jakarta Enterprise Beans (EJB)
`@Stateful` bean, why it fits a shopping cart, and how GlassFish manages its
state and resources.

Main source files:

- [`ShoppingCartBean.java`](../src/main/java/org/nawwa/techmart/service/ShoppingCartBean.java)
- [`CartResource.java`](../src/main/java/org/nawwa/techmart/web/CartResource.java)

## Where `@Stateful` is used

The project has one stateful EJB:

```java
@Stateful
public class ShoppingCartBean implements Serializable {
    private final Map<Long, Integer> quantities = new LinkedHashMap<>();
}
```

It stores one shopper's selected product IDs and quantities between HTTP
requests.

```text
Product ID -> Quantity
1          -> 2
3          -> 1
```

The map is instance state. Each client-associated bean instance has its own map.

## What “stateful” means

A stateful session bean remembers data across multiple method calls from the
same client.

```text
Request 1: add product 10
               |
               v
        cart remembers {10=1}
               |
Request 2: add product 20
               |
               v
        cart remembers {10=1, 20=1}
               |
Request 3: view cart
               |
               v
        returns both products
```

This differs from a stateless bean. A stateless bean must not depend on an
instance remembering one client's previous call because GlassFish may select
any available instance from a pool for the next call.

## How the cart is connected to a browser session

`CartResource` is CDI session-scoped:

```java
@Path("/cart")
@SessionScoped
public class CartResource implements Serializable {

    @EJB
    private ShoppingCartBean cart;
}
```

`@SessionScoped` keeps one `CartResource` for one HTTP session. The injected
stateful EJB reference therefore remains associated with that browser session.

```text
Browser A session                 Browser B session
       |                                 |
       v                                 v
CartResource A                    CartResource B
       |                                 |
       v                                 v
ShoppingCartBean A                ShoppingCartBean B
{product 1 = 2}                   {product 4 = 1}
```

The browser normally identifies its HTTP session using a session cookie. The
server uses that session to find the correct `CartResource`, which holds the
reference to the correct stateful cart.

The state is not shared between shoppers.

## Cart operations

### Add an item

`CartResource` first verifies that the product exists:

```java
catalogService.find(productId);
cart.add(productId, quantity == null ? 1 : quantity);
```

The stateful bean validates and merges the quantity:

```java
public void add(long productId, int quantity) {
    if (quantity < 1) {
        throw new BusinessException(
                ErrorType.VALIDATION,
                "Quantity must be at least 1");
    }
    quantities.merge(productId, quantity, Integer::sum);
}
```

If product `10` already has quantity `2`, adding `3` results in quantity `5`.

### Remove an item

```java
public void remove(long productId) {
    quantities.remove(productId);
}
```

### Read a safe snapshot

```java
public Map<Long, Integer> snapshot() {
    return Map.copyOf(quantities);
}
```

`Map.copyOf()` returns an unmodifiable copy. A caller can read the cart but
cannot directly modify the bean's internal map.

This protects encapsulation:

```text
Internal mutable map -> copied read-only map -> caller
```

### Clear the cart

```java
public void clear() {
    quantities.clear();
}
```

Clearing removes items but keeps the stateful bean alive for later shopping.

### Checkout

```java
public PurchaseOrder checkout() {
    PurchaseOrder order = orderService.placeOrder(cart.snapshot());
    cart.clear();
    return order;
}
```

The order service receives a snapshot rather than the mutable internal map. The
cart is cleared only after `placeOrder()` returns successfully. If checkout
fails, `cart.clear()` is not reached, so the shopper can correct the problem and
try again.

## Lifecycle and `@Remove`

The stateful bean declares:

```java
@Remove
public void close() {
    quantities.clear();
}
```

Calling an `@Remove` method tells GlassFish that the client has finished with
that stateful bean. After the call, the container can destroy the bean instance;
the old reference must not be used again.

`clear()` and `close()` therefore mean different things:

| Method | Clears items | Keeps bean usable |
| --- | --- | --- |
| `clear()` | Yes | Yes |
| `close()` with `@Remove` | Yes | No |

In the current project, `CartResource` calls `clear()` but never calls
`close()`. GlassFish can eventually remove an inactive stateful bean according
to its timeout and lifecycle configuration, but explicit session-end cleanup
would make ownership clearer. A future version could use a `@PreDestroy`
callback on the session-scoped resource to call `cart.close()` safely.

## How GlassFish manages resources

The stateful bean stores conversational data, but the container still controls
its lifecycle and execution.

### Bean instances

Unlike a singleton, a stateful bean is not shared application-wide. Unlike a
stateless bean, one interchangeable pooled instance cannot serve unrelated
clients while preserving their carts.

Conceptually:

```text
Active shopper 1 -> stateful instance 1
Active shopper 2 -> stateful instance 2
Active shopper 3 -> stateful instance 3
```

The number of active carts can therefore affect server memory.

### Passivation and activation

An application server may **passivate** an idle stateful bean: it saves the
bean's conversational state outside active memory so that memory can be used
elsewhere. When the client returns, the server can **activate** the bean and
restore its state.

This is why the cart is serializable:

```java
public class ShoppingCartBean implements Serializable
```

Its `LinkedHashMap<Long, Integer>` state is also serializable. `CartResource`
implements `Serializable` because a session-scoped CDI bean may likewise need
to be passivation-capable.

Passivation is container-dependent and should not be confused with permanent
database storage. A server restart or expired session can still lose an
in-memory cart unless the application explicitly persists it.

### Threads and concurrent requests

Application code does not create threads for a stateful bean. GlassFish invokes
its methods on container-managed threads.

A stateful instance represents one conversation and should not receive
overlapping calls. Browsers can issue parallel requests, so clients should avoid
changing the same cart concurrently. The EJB container enforces stateful-bean
concurrency rules and may serialize, wait for, or reject conflicting access
according to its configuration.

The cart's `LinkedHashMap` is not a concurrent collection; container-controlled
single-instance access is part of the design.

### Transactions

Stateful EJB business methods use container-managed transactions by default.
The current `add()`, `remove()`, `snapshot()`, and `clear()` methods only change
in-memory state, so they do not directly use a database connection.

Checkout database work belongs to the injected stateless `OrderService`, not to
the cart. This separation keeps the stateful bean small and focused.

### Database connections

`ShoppingCartBean` has no `EntityManager` and holds no database connection. It
stores only product IDs and quantities. Product details are loaded through
`CatalogService`, and order persistence is delegated to `OrderService`.

```text
ShoppingCartBean       -> in-memory product IDs and quantities
CatalogService         -> product database reads
OrderService           -> stock validation and order persistence
GlassFish/JPA provider -> persistence contexts and pooled connections
```

Keeping database resources out of a long-lived conversational bean avoids
holding scarce connections for the lifetime of a shopping session.

## Advantages in this application

- **Natural conversation model:** the cart survives several requests.
- **Per-shopper isolation:** each session gets its own cart state.
- **Simple API:** callers use `add()`, `remove()`, and `snapshot()` without
  managing storage themselves.
- **Container lifecycle:** GlassFish creates, associates, passivates, activates,
  and removes instances.
- **No database connection retention:** only small serializable values are held.
- **Business validation location:** invalid quantities are rejected inside the
  cart component.

## Costs and limitations

- Each active shopper needs conversational server state.
- Large numbers of carts can increase memory or passivation storage use.
- HTTP-session affinity or replication may be required in a server cluster.
- An in-memory cart is not durable like a database-backed cart.
- The current code does not explicitly call `close()` when the HTTP session ends.
- Parallel requests against one cart require careful handling.

For a large distributed store, a cart is often stored in a database or a
distributed cache. The stateful EJB is appropriate here because TechMart is a
small Jakarta EE demonstration of server-managed conversational state.

## Stateful versus stateless versus singleton

| Bean type | Instance relationship | Remembers client state? | TechMart example |
| --- | --- | --- | --- |
| `@Stateful` | One instance associated with a client conversation | Yes | `ShoppingCartBean` |
| `@Stateless` | Instances are interchangeable and may be pooled | No | `OrderService` |
| `@Singleton` | One shared instance per deployed application/server | Application-wide state only | `SystemMetrics` |

## Key mental model

Think of a stateful EJB as a server-managed basket assigned to one shopper:

```text
The shopper owns the conversation.
The bean remembers the basket contents.
GlassFish manages the bean instance and its lifecycle.
Stateless services perform database-oriented business operations.
```

