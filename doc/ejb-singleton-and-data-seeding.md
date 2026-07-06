# EJB Singleton and Startup Data Seeding

This guide explains why TechMart uses a Jakarta Enterprise Beans (EJB)
`@Singleton` for `DataSeeder`, what advantages this provides, and how GlassFish
manages the related objects, threads, transactions, and database resources.

Main source file:
[`DataSeeder.java`](../src/main/java/org/nawwa/techmart/config/DataSeeder.java)

## The problem being solved

The demonstration application needs a small product catalog and one login
account. These records should be available as soon as the application starts,
but redeploying the application must not insert the same data repeatedly.

TechMart solves this with three annotations:

```java
@Singleton
@Startup
public class DataSeeder {

    @PostConstruct
    public void seed() {
        // Add demo data only when the relevant table is empty.
    }
}
```

Each annotation has a separate responsibility:

| Annotation | Responsibility |
| --- | --- |
| `@Singleton` | GlassFish creates one managed bean instance per application |
| `@Startup` | GlassFish creates that instance during application deployment |
| `@PostConstruct` | GlassFish calls `seed()` after dependency injection finishes |

Together they produce a predictable startup hook.

## Startup lifecycle

```text
GlassFish deploys TechMart
        |
        v
Creates one DataSeeder instance
        |
        v
Injects CatalogService and UserService EJB references
        |
        v
Calls @PostConstruct seed()
        |
        +--> Count products
        |      |
        |      +--> Empty: insert demo products
        |      +--> Not empty: leave products unchanged
        |
        +--> Count users
               |
               +--> Empty: register the demo user
               +--> Not empty: leave users unchanged
```

Application code never calls `new DataSeeder()` and does not normally call
`seed()` itself. GlassFish controls the bean lifecycle.

## Why `@Singleton` is used here

`DataSeeder` coordinates one application-wide initialization job. Creating a
pool of interchangeable seeder instances would provide no benefit because the
job is not serving concurrent user requests.

Using an EJB singleton gives the application:

- **One startup coordinator:** only one `DataSeeder` instance exists in the
  deployed application.
- **A managed lifecycle:** GlassFish creates and destroys the bean at the correct
  times.
- **Dependency injection:** EJB services can be injected using `@EJB`.
- **Container services:** calls can use container-managed transactions,
  security, interception, and concurrency rules.
- **No static global state:** the application does not need a manual
  `getInstance()` implementation.

`@Singleton` alone does not guarantee eager creation. Without `@Startup`,
GlassFish could wait until another component first requests the bean. The
combination is what makes it suitable for deployment-time initialization.

## Why `@PostConstruct` is used

```java
@PostConstruct
public void seed() {
```

The callback runs after GlassFish has created the bean and injected its EJB
references. Therefore these fields are ready before `seed()` uses them:

```java
@EJB
private CatalogServiceLocal catalogService;

@EJB
private UserServiceLocal userService;
```

Calling the services from a constructor would be incorrect because dependency
injection is not guaranteed to be complete while the constructor is running.

## Preventing duplicate demo data

The products are inserted only when the product table is empty:

```java
if (catalogService.count() == 0) {
    catalogService.create(...);
    catalogService.create(...);
    catalogService.create(...);
}
```

The user is handled independently:

```java
if (userService.count() == 0) {
    userService.register(
            "demo",
            "demo@techmart.local",
            "demo1234".toCharArray());
}
```

Separate checks matter. For example, an existing user should not prevent an
empty product catalog from being populated.

The checks also make the demonstration seeder **repeat-safe for its normal
single-server use case**:

```text
First deployment:   empty tables -> insert demo records
Later deployment:   records exist -> insert nothing
```

`@Singleton` does not mean that `seed()` runs once forever. A new singleton is
created whenever the application is redeployed or the server restarts. The
database checks are what prevent ordinary redeployments from duplicating data.

## How resources are managed

The word “singleton” applies only to the `DataSeeder` bean instance. It does not
mean that one database connection, one transaction, or one instance of every
service is kept forever.

### 1. EJB references

The injected fields are container-managed EJB references:

```java
@EJB
private CatalogServiceLocal catalogService;
```

Conceptually, GlassFish injects a managed reference or proxy rather than asking
`DataSeeder` to construct the service. Calls pass through the container, which
can apply transaction and lifecycle behavior.

The implementations are `@Stateless` beans:

- [`CatalogService.java`](../src/main/java/org/nawwa/techmart/service/CatalogService.java)
- [`UserService.java`](../src/main/java/org/nawwa/techmart/security/UserService.java)

GlassFish may keep a pool of stateless bean instances and choose an available
instance for a call. `DataSeeder` does not own or permanently reserve one.

```text
One DataSeeder
      |
      +--> managed CatalogService reference --> stateless bean pool
      |
      +--> managed UserService reference ----> stateless bean pool
```

### 2. Entity managers

`DataSeeder` deliberately contains no `EntityManager`. Database operations are
encapsulated inside the two service beans:

```java
@PersistenceContext(unitName = "techmartPU")
private EntityManager entityManager;
```

GlassFish supplies the persistence context. The services use it to query or
persist entities, and application code does not call `close()` on this injected
`EntityManager`.

This separation keeps responsibilities clear:

| Component | Responsibility |
| --- | --- |
| `DataSeeder` | Decide whether startup data is required |
| `CatalogService` | Validate and persist products |
| `UserService` | Validate users, hash passwords, and persist accounts |
| GlassFish/JPA provider | Manage persistence contexts and database access |

### 3. Database connections

The JPA provider obtains database connections from the configured data source
when database work needs them. Connections can be returned to the server's pool
after use and reused by later operations.

The singleton therefore does **not** hold a PostgreSQL connection for the
application's entire lifetime. This is important because permanently reserving
a connection would waste a limited resource.

### 4. Transactions

The service calls go through EJB container boundaries. With the default
container-managed transaction behavior, business methods use `REQUIRED`: they
join an existing transaction when one exists or the container starts one when
needed.

JPA changes are synchronized with the applicable transaction. If an unchecked
failure occurs, the container can roll that transaction back instead of leaving
partially written data inside that transaction.

This simple seeder should not be treated as a full database migration engine or
assumed to make every call in the entire method one permanent, cross-deployment
migration transaction. Production schema and reference-data migrations need
explicit versioning and transaction rules.

### 5. Threads and concurrency

GlassFish invokes the lifecycle callback using a container-managed thread.
Application code must not create its own thread inside the bean.

Singleton EJBs use container-managed concurrency by default. Unless configured
otherwise, an exclusive write lock is the default for singleton business and
timeout methods. That protects mutable singleton state from simultaneous method
execution.

For `DataSeeder`, concurrency is minimal because `seed()` is a startup callback
and the bean exposes no business methods. The main value here is controlled
startup, not shared mutable state.

The project's other singleton,
[`SystemMetrics.java`](../src/main/java/org/nawwa/techmart/service/SystemMetrics.java),
demonstrates concurrency more directly:

```java
@Lock(LockType.WRITE)
public void orderQueued() {
    ordersQueued++;
}

@Lock(LockType.READ)
public Map<String, Object> snapshot() {
    // Read the counters.
}
```

Write locks serialize counter updates, while read locks allow concurrent
snapshots when no writer holds the lock.

### 6. Cleanup

When TechMart is undeployed or GlassFish stops, the container destroys the
singleton instance. Managed EJB references, persistence contexts, transactions,
and connection-pool resources remain the container's responsibility.

If the class later acquires a resource that needs application-specific cleanup,
it can declare a `@PreDestroy` callback. No such callback is needed for the
current injected EJB references.

## Why not use a manual Java singleton?

A traditional Java singleton often looks like this:

```java
public final class DataSeeder {
    private static final DataSeeder INSTANCE = new DataSeeder();

    private DataSeeder() {
    }

    public static DataSeeder getInstance() {
        return INSTANCE;
    }
}
```

That only controls Java object construction. It does not automatically provide:

- EJB injection;
- deployment-time startup;
- container-managed transactions;
- managed concurrency;
- server lifecycle callbacks;
- integration with GlassFish monitoring and interception.

The EJB singleton is therefore a server-managed application component, not just
an implementation of the classic Singleton design pattern.

## Why not use `@Stateless` for `DataSeeder`?

`@Stateless` is appropriate for short, independent operations that may be
served by a pool of bean instances. TechMart correctly uses it for
`CatalogService` and `UserService`.

`DataSeeder` has a different purpose:

| Requirement | `@Singleton @Startup` | `@Stateless` |
| --- | --- | --- |
| Create during deployment | Yes | Not a startup hook |
| One coordinator instance | Yes | Usually pooled |
| Serve many independent calls | Not its purpose | Yes |
| Suitable for startup initialization | Yes | No |

The seeder coordinates initialization; the stateless services perform the
individual database operations.

## Limitations of this approach

This implementation is suitable for a local demonstration, but its simplicity
has limits:

- `count() == 0` only answers whether a table is empty; it does not verify each
  required record individually.
- A singleton is normally one instance per application and server process, not
  one global instance across every node in a cluster.
- Multiple application nodes starting together could race unless database
  constraints or another coordination mechanism prevents duplicates.
- Demo records are not versioned, so changing the desired seed data does not
  automatically update an existing database.
- Startup data and database schema evolution are not tracked as migrations.

For production systems, use a migration tool such as Flyway or Liquibase. Such
tools record migration versions, coordinate schema changes, and make deployment
history auditable. An EJB startup seeder remains useful for prototypes, tests,
and small demonstrations.

## Choosing the right EJB type

Use this simple decision guide:

```text
Does the component coordinate one application-wide startup task?
    Yes -> @Singleton + @Startup + @PostConstruct

Does it hold shared in-memory state used by many callers?
    Yes -> @Singleton with explicit @Lock rules

Does it perform independent request or database operations?
    Yes -> @Stateless

Does it consume messages from JMS?
    Yes -> @MessageDriven
```

## Key mental model

Think of `DataSeeder` as a startup coordinator, not as a database resource:

```text
DataSeeder decides what initialization is needed.
Stateless services perform the business operations.
JPA performs persistence work.
GlassFish manages instances, threads, transactions, and resource access.
PostgreSQL stores the resulting data across restarts.
```

