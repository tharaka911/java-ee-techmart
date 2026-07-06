# TechMart Performance Tuning Guide

## Purpose

TechMart uses Jakarta Persistence with a GlassFish-managed JDBC datasource.
This allows database connections to be reused instead of creating a new
physical PostgreSQL connection for every API request.

This guide identifies where to tune the main resources involved in a TechMart
stress test:

- JDBC connection pooling;
- GlassFish request threads;
- PostgreSQL connections and memory;
- GlassFish JVM memory;
- JMeter load-generator memory.

The values below are starting points for a development or test environment.
They are not proof that the application supports a particular user count.
Capacity must be confirmed with JMeter results and server monitoring.

## Current TechMart database configuration

The datasource is declared in:

```text
src/main/java/org/nawwa/techmart/config/TechMartApplication.java
```

Its JNDI name is:

```text
java:app/jdbc/TechMartDS
```

The JPA persistence unit refers to this datasource in:

```text
src/main/resources/META-INF/persistence.xml
```

Application services receive a transaction-scoped `EntityManager` through
`@PersistenceContext`. They do not call `DriverManager` or manually create a
new JDBC connection for each request. GlassFish obtains and returns physical
connections through its managed datasource infrastructure.

The project currently does not specify explicit datasource pool sizes. The
server therefore controls the effective defaults.

## Important sizing rule

Concurrent users and database connections are not the same measurement.

```text
10,000 JMeter users != 10,000 JDBC connections
```

Many users may be registering, waiting, viewing results, using JMS, or doing
work that does not require a database connection at exactly the same moment.
A database pool should normally contain a much smaller number of connections,
such as 30 to 100, depending on query duration, server CPU, PostgreSQL capacity,
and measured connection wait time.

Setting the JDBC pool to thousands of connections can reduce performance by
increasing memory usage, context switching, lock contention, and PostgreSQL
backend-process overhead.

## 1. JDBC connection-pool tuning

### Option A: Tune the application-defined datasource

Add standard pool attributes to `@DataSourceDefinition` in
`TechMartApplication.java`:

```java
@DataSourceDefinition(
        name = "java:app/jdbc/TechMartDS",
        className = "org.postgresql.ds.PGSimpleDataSource",
        serverName = "localhost",
        portNumber = 5432,
        databaseName = "techmart",
        user = "postgres",
        password = "postgres",
        initialPoolSize = 10,
        minPoolSize = 10,
        maxPoolSize = 50,
        maxIdleTime = 300,
        loginTimeout = 10
)
```

Suggested first test configuration:

| Parameter | Starting value | Purpose |
| --- | ---: | --- |
| Initial pool size | 10 | Connections prepared when the pool starts |
| Minimum pool size | 10 | Minimum ready connections retained |
| Maximum pool size | 50 | Maximum simultaneous allocated connections |
| Maximum idle time | 300 seconds | Removes excess idle connections |
| Login timeout | 10 seconds | Limits connection-establishment waiting |

Redeploy TechMart after changing the annotation.

### Option B: Use an explicit GlassFish JDBC pool

For production-like administration, create a server-managed JDBC connection
pool and JDBC resource in GlassFish. This provides more advanced settings,
monitoring, validation, leak detection, and command-line administration.

Open the GlassFish Administration Console:

```text
http://localhost:4848
```

Navigate to:

```text
Resources > JDBC > JDBC Connection Pools
```

Important settings include:

- initial and minimum pool size;
- maximum pool size;
- maximum wait time;
- idle timeout;
- connection validation;
- statement cache size;
- connection leak timeout and reclamation.

Do not define a server resource and retain an application resource with the
same JNDI name. If TechMart is migrated to a server-managed resource, update
the datasource definition and `persistence.xml` together to avoid a duplicate
resource.

## 2. GlassFish thread-pool tuning

GlassFish request threads accept API traffic. If all request threads are busy,
new requests wait even when PostgreSQL still has capacity.

In the Administration Console, navigate to:

```text
Configurations > server-config > Thread Pools
```

Inspect the pool used by the HTTP listener, commonly `http-thread-pool`.
Useful settings include:

| Parameter | Meaning |
| --- | --- |
| Minimum thread-pool size | Threads retained and ready for work |
| Maximum thread-pool size | Maximum requests processed concurrently |
| Idle thread timeout | Time unused threads remain available |
| Maximum queue size | Work that can wait before rejection |

A reasonable local starting range is 50 to 200 maximum request threads. The
correct value depends on CPU cores, request duration, available heap, JDBC pool
size, and asynchronous work.

Do not automatically set the thread pool to 10,000. A very large thread count
can exhaust memory and increase CPU scheduling overhead. The thread pool may be
larger than the JDBC pool because not every request holds a connection for its
entire lifetime, but a large difference can cause database-connection waits.

## 3. PostgreSQL tuning

First locate the active configuration and inspect the current limit:

```bash
psql -U postgres -d techmart -c "SHOW config_file;"
psql -U postgres -d techmart -c "SHOW max_connections;"
psql -U postgres -d techmart -c "SHOW shared_buffers;"
```

The main file is `postgresql.conf`. Example development starting values are:

```conf
max_connections = 150
shared_buffers = 1GB
```

The appropriate memory value depends on the machine. PostgreSQL usually needs
a restart after changing `max_connections`.

Maintain this relationship:

```text
sum of all application pool maximums + administration reserve
    <= PostgreSQL max_connections
```

For example, a TechMart pool of 50 with PostgreSQL `max_connections = 100`
leaves capacity for administration, monitoring, deployment operations, and
other clients.

Increasing `max_connections` without sufficient RAM can make PostgreSQL less
stable. Query performance, indexes, lock waits, and transaction duration should
be investigated before increasing the limit repeatedly.

## 4. GlassFish JVM tuning

In the Administration Console, navigate to:

```text
Configurations > server-config > JVM Settings > JVM Options
```

Example options for a development machine with sufficient memory:

```text
-Xms1g
-Xmx4g
```

`-Xms` sets the initial heap and `-Xmx` sets the maximum heap. Do not allocate
all machine memory to GlassFish. PostgreSQL, JMeter, the operating system, and
development tools also require memory.

Restart GlassFish after changing JVM memory options.

During a test, monitor:

- used and committed heap;
- garbage-collection pause time;
- thread count;
- CPU usage;
- `OutOfMemoryError` messages;
- GlassFish server-log warnings.

## 5. JMeter memory tuning

JMeter runs in a different JVM from GlassFish. Increasing the GlassFish heap
does not increase JMeter memory.

Run large plans in non-GUI mode with an explicit heap:

```bash
HEAP="-Xms1g -Xmx4g -XX:MaxMetaspaceSize=512m" ./jmeter \
  -n \
  -t "/Users/tharaka/nawwa-java/nawwa-techmart/doc/techmart-register-5000-users-existing-product-jmeter.jmx" \
  -l "$HOME/Downloads/techmart-5000-results.jtl" \
  -e \
  -o "$HOME/Downloads/techmart-5000-report"
```

For large tests:

- close JMeter GUI listeners;
- avoid View Results Tree during the load test;
- store only required result fields;
- monitor JMeter CPU and heap separately from GlassFish;
- use distributed JMeter generators if one machine cannot create the intended
  load without becoming the bottleneck.

## Recommended staged test process

Do not begin tuning with the 5,000-user plan. Establish a baseline and increase
load gradually:

| Stage | Users | Purpose |
| --- | ---: | --- |
| Baseline | 1-10 | Verify functional correctness |
| Small concurrency | 50 | Confirm sessions, carts, and stock locking |
| Medium load | 500 | Identify early resource limits |
| High load | 1,500 | Measure sustained contention and queueing |
| Stress load | 5,000 | Find the failure or saturation boundary |
| Extreme load | 10,000 | Run only after lower stages are stable |

Change one major parameter at a time. Record the configuration and compare it
with the previous result. Otherwise, it is difficult to identify which change
improved or reduced performance.

## Metrics to record

Collect at least these values for every run:

| Area | Metrics |
| --- | --- |
| JMeter | Throughput, average, median, p90, p95, p99, errors |
| HTTP | `200`, expected `409`, unexpected `4xx`, `5xx`, timeouts |
| JDBC pool | Connections used, free connections, wait queue, wait time |
| PostgreSQL | Active connections, slow queries, locks, CPU, disk I/O |
| GlassFish | HTTP threads, queued requests, heap, GC, CPU |
| Business correctness | Successful orders, rejected orders, final stock |

For the existing-product concurrency tests, an HTTP `409 Conflict` caused by
exhausted stock is an expected business result. It must be separated from real
technical failures such as HTTP `500`, connection refusal, or timeout.

## Example tuning record

Use a table like this in the final performance report:

| Run | Users | JDBC max | HTTP threads | PostgreSQL max | GlassFish heap | p95 | Errors |
| --- | ---: | ---: | ---: | ---: | --- | ---: | ---: |
| Baseline | 50 | 32 | Default | 100 | Default | Record result | Record result |
| Tune 1 | 500 | 50 | 100 | 100 | 2 GB | Record result | Record result |
| Tune 2 | 1,500 | 75 | 150 | 150 | 4 GB | Record result | Record result |

These are example experiment values, not guaranteed optimum settings.

## Warning signs and likely causes

| Observation | Likely area to investigate |
| --- | --- |
| Requests wait while database CPU is low | JDBC pool or HTTP thread queue |
| PostgreSQL reports too many clients | Pool maximums or leaked connections |
| Many HTTP `500` responses | Server log, transaction, JMS, database errors |
| High response time with row-lock waits | Same-product checkout contention |
| GlassFish uses continuous high CPU | Excess threads, GC, application work |
| JMeter CPU reaches its limit first | Load generator is the bottleneck |
| More successful orders than stock | Critical stock-consistency defect |

## Recommended initial configuration

For the first controlled test on a machine with at least 8 GB available RAM:

```text
JDBC minimum pool:       10
JDBC maximum pool:       50
HTTP maximum threads:    100
PostgreSQL connections:  100-150
GlassFish heap:           1-4 GB
JMeter heap:              1-4 GB
```

These values are intentionally conservative. Increase them only when monitoring
shows that the corresponding resource is saturated and the next layer has
enough capacity.

## Conclusion

TechMart already uses a container-managed datasource rather than opening a new
JDBC connection manually for every request. The remaining work is to configure
and validate the pool, server threads, PostgreSQL limits, and JVM memory as one
capacity chain.

Supporting 5,000 or 10,000 concurrent JMeter users cannot be established from
configuration alone. It requires repeatable stress tests, monitored resource
usage, correct stock results, acceptable response-time percentiles, and no
unexpected errors.
