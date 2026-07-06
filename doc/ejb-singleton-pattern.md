# Singleton EJBs in TechMart

This guide explains every Jakarta EJB `@Singleton` in TechMart, why each one is
shared, and how GlassFish manages its lifecycle, concurrency, and resources.

The project uses two singleton beans:

| Class | Purpose |
| --- | --- |
| [`DataSeeder`](../src/main/java/org/nawwa/techmart/config/DataSeeder.java) | Coordinate demo-data initialization during deployment |
| [`SystemMetrics`](../src/main/java/org/nawwa/techmart/service/SystemMetrics.java) | Hold shared in-memory application counters |

For a deeper discussion focused specifically on startup data, see
[`ejb-singleton-and-data-seeding.md`](ejb-singleton-and-data-seeding.md).

## What an EJB singleton means

```java
@Singleton
public class ExampleBean {
}
```

GlassFish creates one managed instance of that bean for the deployed application
in that server process. Every injected reference to the bean reaches the same
shared instance.

```text
Caller A ----\
Caller B -----+--> one Singleton EJB instance
Caller C ----/
```

This is useful for application-wide coordination or small shared in-memory
state. It is not appropriate for data that must be isolated per user.

## Singleton 1: `DataSeeder`

```java
@Singleton
@Startup
public class DataSeeder {

    @PostConstruct
    public void seed() {
        // Insert demo records when the tables are empty.
    }
}
```

`DataSeeder` needs one coordinator during deployment. It does not serve normal
user requests or keep long-term business state.

The annotations work together:

| Annotation | Meaning in this class |
| --- | --- |
| `@Singleton` | Create one seeder instance |
| `@Startup` | Create it eagerly during deployment |
| `@PostConstruct` | Run `seed()` after EJB injection completes |

### Lifecycle

```text
Deploy application
      |
      v
Create DataSeeder
      |
      v
Inject CatalogService and UserService
      |
      v
Run seed()
      |
      +--> Insert products if product count is zero
      +--> Insert demo user if user count is zero
```

The table checks are still required. `@Singleton` means one instance for the
current deployment, not one execution for the lifetime of the database. Server
restarts and application redeployments create a new bean.

### Resources

`DataSeeder` injects stateless EJB references:

```java
@EJB
private CatalogServiceLocal catalogService;

@EJB
private UserServiceLocal userService;
```

It does not own those service instances. GlassFish supplies managed references
and may route calls to instances from the stateless bean pools.

The seeder also holds no `EntityManager` or database connection. Database work
is delegated to the services, whose persistence contexts and connections are
container-managed.

## Singleton 2: `SystemMetrics`

```java
@Singleton(name = "SystemMetrics")
@Startup
public class SystemMetrics {
    private final LocalDateTime startedAt = LocalDateTime.now();
    private long ordersQueued;
    private long ordersCompleted;
    private long ordersFailed;
}
```

All callers need to update the same counters. A stateless bean would be wrong
for this design because pooled instances could each hold different counter
values.

`@Startup` creates the bean during deployment, so `startedAt` represents when
this application instance began running rather than when monitoring was first
requested.

## Where `SystemMetrics` is used

Four components share the singleton:

| Caller | Use |
| --- | --- |
| [`OrderService`](../src/main/java/org/nawwa/techmart/service/OrderService.java) | Increment queued orders after sending a JMS message |
| [`OrderProcessorMDB`](../src/main/java/org/nawwa/techmart/messaging/OrderProcessorMDB.java) | Record message-processing failures |
| [`OrderCompletionTimer`](../src/main/java/org/nawwa/techmart/service/OrderCompletionTimer.java) | Record completed orders and timer failures |
| [`MonitoringResource`](../src/main/java/org/nawwa/techmart/web/MonitoringResource.java) | Return a snapshot through the REST API |

```text
OrderService -----------\
OrderProcessorMDB -------+--> SystemMetrics --> /api/monitoring
OrderCompletionTimer ---/
```

Because these callers can run on different container threads, access to the
shared fields must be coordinated.

## Concurrency and locks

Singleton EJBs use container-managed concurrency by default. TechMart makes the
lock intent explicit:

```java
@Lock(LockType.WRITE)
public void orderQueued() {
    ordersQueued++;
}
```

A write lock gives one invocation exclusive access to the bean. This prevents
two threads from performing a lost update on a counter.

```text
Unsafe idea:
Thread A reads 10             Thread B reads 10
Thread A writes 11            Thread B writes 11
Expected 12, actual 11
```

The snapshot uses a read lock:

```java
@Lock(LockType.READ)
public Map<String, Object> snapshot() {
    // Copy the counter values.
}
```

Multiple readers may run together, but a reader does not run at the same time
as a writer. The returned map is a new snapshot, so callers do not receive
direct access to the singleton's fields.

| Lock | Concurrent readers | Concurrent writers | Best use |
| --- | --- | --- | --- |
| `READ` | Allowed | Blocked | Operations that only observe state |
| `WRITE` | Blocked | One at a time | Operations that modify state |

Without an explicit method or class lock, a container-managed singleton uses a
write lock by default. Explicit annotations make the intended behavior clearer
and allow concurrent reads.

## Resource management

### Memory

There is one instance of each singleton bean, so its fields remain in server
memory for that deployment.

`SystemMetrics` stores only a timestamp and three numbers. This is inexpensive.
A singleton should not become an unbounded cache because every retained object
consumes application-wide memory until removed or the bean is destroyed.

### Threads

The singleton does not create or own threads. GlassFish invokes methods using
container-managed threads and applies the declared locks before entering a
method.

Calls should remain short. A slow operation under `WRITE` blocks every other
reader and writer for that singleton.

### Transactions

EJB business methods use container-managed transactions by default. GlassFish
establishes the applicable transaction context around a call.

`SystemMetrics` changes only memory and uses no database transaction directly.
`DataSeeder` calls transactional stateless services that perform JPA work. A
singleton does not automatically make all its state durable or turn every
operation into one database transaction.

### Database connections

Neither singleton stores a JDBC connection:

- `SystemMetrics` performs no database access.
- `DataSeeder` delegates persistence to stateless services.

JPA obtains connections from the configured data source as needed and returns
them to the connection pool according to container/provider behavior. The
singleton does not reserve a database connection for its lifetime.

### Destruction

When the application is undeployed or the server stops, GlassFish destroys the
singleton instances. A bean can define `@PreDestroy` if it owns
application-specific cleanup work. The current singletons only use
container-managed references and need no manual close operation.

## Advantages of the singleton design

### For `DataSeeder`

- One managed startup coordinator
- Eager deployment-time initialization
- EJB dependency injection
- No manual construction or static initialization
- Clear separation between coordination and persistence services

### For `SystemMetrics`

- One consistent counter set for all application components
- Container-managed thread safety
- Cheap in-memory reads and updates
- Simple injection into EJB and REST components
- No external metrics database needed for the demonstration

## Important limitations

### One server process is not an entire cluster

EJB singleton scope is not a promise of one global instance across all machines.
If TechMart runs on three independent application-server nodes, each node can
have its own `SystemMetrics` and `DataSeeder` instance.

```text
Node 1 -> SystemMetrics counters for node 1
Node 2 -> SystemMetrics counters for node 2
Node 3 -> SystemMetrics counters for node 3
```

Cluster-wide metrics need an external metrics system or shared durable store.
Cluster-safe data seeding needs database constraints and migration coordination.

### In-memory metrics are temporary

The `SystemMetrics` counters reset when the application restarts or redeploys.
They are useful for demonstration and local observation, not auditing or billing.

### Locks can reduce throughput

Every update uses the same singleton write lock. That is acceptable for three
small counters, but a high-volume system would use a dedicated metrics library,
non-blocking counters, or an external monitoring platform.

### Startup seeding is not migration management

`count() == 0` is simple but does not version changes, coordinate multiple
nodes, or verify individual seed records. Production schema and reference-data
changes should use Flyway, Liquibase, or an equivalent migration system.

## EJB singleton versus a manual Java singleton

A manual singleton usually has a static instance and private constructor:

```java
public final class Metrics {
    private static final Metrics INSTANCE = new Metrics();

    private Metrics() {
    }

    public static Metrics getInstance() {
        return INSTANCE;
    }
}
```

That pattern controls object construction but does not provide GlassFish
services.

| Capability | EJB `@Singleton` | Manual Java singleton |
| --- | --- | --- |
| Dependency injection | Container-managed | Manual |
| Startup lifecycle | `@Startup`, `@PostConstruct` | Custom code |
| Concurrency | `@Lock` and container enforcement | Developer-managed |
| Transactions | Container-managed | Developer-managed |
| Interceptors/security | Integrated | Custom code |
| Destruction callback | `@PreDestroy` | Custom shutdown handling |

## Singleton versus application scope

CDI `@ApplicationScoped` also creates shared application state, but it is a CDI
scope rather than an EJB session-bean type. EJB singleton is useful here because
the project relies on EJB lifecycle, startup, transaction, injection, and
concurrency services.

The choice should be driven by required container behavior, not only by the need
for one Java object.

## Choosing the correct bean type

```text
One application-wide coordinator or shared state?
    -> @Singleton

One client's multi-request conversation?
    -> @Stateful

Independent operations with no client-specific instance state?
    -> @Stateless

Asynchronous JMS message consumption?
    -> @MessageDriven
```

## Key mental model

```text
DataSeeder:
One startup coordinator; services own the database work.

SystemMetrics:
One shared in-memory counter set; locks protect concurrent access.

GlassFish:
Creates the beans, injects references, runs managed threads,
applies locks and transactions, and destroys beans at undeployment.
```

