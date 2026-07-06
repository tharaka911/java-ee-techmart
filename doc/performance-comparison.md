# Legacy vs Asynchronous Order Processing

This document compares a legacy blocking order flow with TechMart's new
JMS-based asynchronous flow. It explains concurrency, response time,
throughput, expected improvement, system limits, and how to produce defensible
performance measurements.

## Executive summary

The legacy design processes one complete order before allowing the next waiting
order to finish. If the slow operation takes three seconds, one serialized
worker can complete only about:

```text
1 order / 3 seconds = 0.33 orders per second
```

TechMart saves the order, reserves stock, and sends its ID to JMS before
returning the checkout response. The three-second demonstration delay runs
through the EJB Timer Service without holding the checkout request or sleeping
an MDB worker thread.

The practical result is:

- customers receive checkout responses much sooner;
- multiple orders can be accepted concurrently;
- slow completion work no longer serializes HTTP requests;
- the queue absorbs short traffic bursts;
- final capacity is still limited by GlassFish, PostgreSQL, JMS, and external
  service resources.

The source code does not provide a trustworthy maximum number of concurrent
orders. That number must be measured in the deployed environment.

## Important terminology correction

“Monolithic” does not automatically mean “unable to handle concurrency.” A
monolith can use thread pools, asynchronous work, database locking, and queues.

TechMart itself is deployed as one WAR and can still process work
asynchronously. The important difference is:

```text
Legacy problem: serialized and blocking order processing
New design:     short synchronous checkout + queued background processing
```

The performance benefit comes from removing slow work from the request path,
not simply from changing the architectural label.

## Compared systems

### Legacy blocking system

The assumed legacy behavior is:

```text
Request 1 -> reserve stock -> slow processing for 3 s -> complete -> response
Request 2 ------------------------------------------------ waits -----------^
Request 3 ------------------------------------------------ waits -----------^
```

Only one order enters the slow section at a time. Other requests wait until the
current order finishes.

Consequences:

- the HTTP request remains open during slow work;
- one request occupies a server worker for the entire duration;
- waiting time grows with queue position;
- a slow dependency directly slows the customer response;
- traffic bursts can exhaust request threads or trigger timeouts.

### New TechMart system

The implemented checkout flow is:

```text
HTTP checkout request
        |
        v
Validate cart and lock product rows
        |
        v
Reserve stock and persist QUEUED order
        |
        v
Send order ID to JMS OrderQueue
        |
        v
Return checkout response

JMS OrderQueue
        |
        v
OrderProcessorMDB sets PROCESSING
        |
        v
EJB Timer Service schedules completion without sleeping
        |
        v approximately 3 seconds later
OrderCompletionTimer sets COMPLETED
        |
        v
NotificationService runs asynchronously
```

The main implementation files are:

- [`OrderService.java`](../src/main/java/org/nawwa/techmart/service/OrderService.java)
- [`OrderProcessorMDB.java`](../src/main/java/org/nawwa/techmart/messaging/OrderProcessorMDB.java)
- [`OrderCompletionTimer.java`](../src/main/java/org/nawwa/techmart/service/OrderCompletionTimer.java)
- [`NotificationService.java`](../src/main/java/org/nawwa/techmart/service/NotificationService.java)

## What remains synchronous

Asynchronous processing does not make every checkout step asynchronous.
TechMart still performs these operations before returning:

1. Validate cart quantities.
2. Lock the relevant product rows.
3. Verify available stock.
4. Deduct stock.
5. Build and persist the order.
6. Flush JPA to obtain the order ID.
7. Send the order ID to JMS.

These steps protect correctness. The customer waits for them, but does not wait
for the simulated payment/shipping delay or notification.

Therefore:

```text
Checkout response time
    = validation + database transaction + JMS send + HTTP overhead

Final completion time
    = checkout time + queue delay + processing delay
```

## What becomes concurrent

Different requests can perform independent work at the same time, subject to
the available server pools and database locks.

```text
Order A: save -> queue -> response -----> timer -----> complete
Order B:   save -> queue -> response -----> timer -----> complete
Order C:     save -> queue -> response -----> timer -----> complete
```

The code does not call `Thread.sleep(3000)` inside the MDB. Sleeping would hold
one MDB worker per order for three seconds. Instead, the MDB schedules a timer
and releases its worker quickly.

This distinction makes burst handling substantially better.

## Calculated comparison using the three-second delay

The project uses this demonstration delay:

```java
private static final long DEMO_PROCESSING_DELAY_MILLISECONDS = 3_000;
```

The following numbers are **analytical estimates**, not benchmark results.

### Assumptions

For a simple comparison, assume:

- all orders arrive at the same time;
- the legacy system has one serialized worker;
- each legacy order holds that worker for exactly 3 seconds;
- TechMart's validation, database, and JMS overhead is small relative to the
  demonstration delay;
- enough timer, database, and server capacity exists for the tested batch;
- the orders do not all contend for the same product row.

### Legacy formulas

With processing time `S = 3 seconds` and `N` simultaneous orders:

```text
Maximum serialized throughput = 1 / S
                              = 1 / 3
                              = 0.33 orders/second

First order completes = S
Last order completes  = N x S
Average completion    = S x (N + 1) / 2
```

### Idealized TechMart formula

Let `E` be the time needed to validate, persist, and enqueue each order.

```text
Customer response       approximately E
Order completion        approximately E + 3 seconds
Batch completion        approximately enqueue time + 3 seconds
```

`E` is not measured in this repository and must not be presented as a known
number.

### Example batch comparison

| Simultaneous orders | Legacy last completion | Legacy average completion | Idealized new completion* | Idealized batch speedup* |
| ---: | ---: | ---: | ---: | ---: |
| 1 | 3 s | 3 s | about 3 s + overhead | about 1x |
| 10 | 30 s | 16.5 s | about 3 s + overhead | up to 10x |
| 50 | 150 s | 76.5 s | about 3 s + overhead | up to 50x |
| 100 | 300 s | 151.5 s | about 3 s + overhead | up to 100x |

\*These are best-case illustrations. They assume the asynchronous system has
enough resources to overlap the demonstration delay for every order. They are
not guaranteed production results.

The strongest improvement is customer-visible response time. TechMart can
return once the order is safely stored and queued instead of waiting for final
completion.

## Timeline example: ten simultaneous orders

### Legacy serialized flow

```text
Time:    0    3    6    9   12   15   18   21   24   27   30 seconds
         |----|----|----|----|----|----|----|----|----|----|
Order:      1    2    3    4    5    6    7    8    9   10
```

The tenth customer waits approximately 30 seconds.

### Idealized asynchronous flow

```text
Time:    0                                     3+ seconds
         |-----------------------------------------|
Queue:   1 2 3 4 5 6 7 8 9 10 accepted quickly
Timers:  [--------- non-blocking delay ---------]
Result:  completions occur near the end of the delay
```

Actual completion times spread according to database work, queue delivery,
timer scheduling, and server load.

## Concurrency and stock correctness

Concurrent checkout must not allow two customers to buy the same final unit.
`OrderService` loads each product using:

```java
LockModeType.PESSIMISTIC_WRITE
```

For two orders buying the same one-unit product:

```text
Checkout A -> obtains row lock -> sees stock 1 -> changes it to 0 -> commits
Checkout B -> waits for lock    -> sees stock 0 -> returns HTTP 409
```

This is intentional serialization of a small critical section. It protects
inventory while allowing unrelated orders to progress concurrently.

```text
Same product row:       requests may wait for one another
Different product rows: requests can usually progress independently
```

Concurrency is valuable only when business correctness remains intact.

The runnable two-session overselling test is documented in
[`api-testing-guide.md`](api-testing-guide.md#test-2-prove-that-checkout-prevents-overselling).

## Queue benefits

JMS provides load decoupling between checkout and order processing.

### Without a queue

```text
HTTP capacity == slow-processing capacity
```

When the slow operation is overloaded, checkout requests wait or fail directly.

### With a queue

```text
HTTP requests -> accepted orders -> queue -> background consumers
```

The queue can absorb a short burst even when background processing is slower
than order arrival.

This does not create unlimited capacity. If orders arrive faster than they can
be completed for a sustained period, the queue depth continues to grow.

```text
Arrival rate > completion rate for a long time
                 |
                 v
          growing backlog and delay
```

A production system must monitor queue depth, oldest-message age, redelivery,
and failed/dead-letter messages.

## How many concurrent orders can TechMart handle?

There is no correct fixed number in the source code.

Capacity depends on the deployed environment:

| Resource | Why it matters |
| --- | --- |
| GlassFish HTTP thread pool | Limits active HTTP request execution |
| Stateless EJB pool | Limits simultaneous service invocations |
| MDB consumer pool | Limits simultaneous JMS message handling |
| EJB timer capacity | Limits callback scheduling and execution |
| Asynchronous EJB executor | Limits notification workers |
| JDBC connection pool | Limits concurrent database operations |
| PostgreSQL locks and capacity | Control conflicting transactions and query throughput |
| CPU and memory | Bound all processing and in-memory state |
| JMS broker resources | Bound enqueue rate, delivery rate, and backlog |
| External payment/shipping APIs | Usually impose their own concurrency and rate limits |

The current project does not define these pool sizes in repository
configuration. GlassFish defaults and local machine capacity therefore decide
the practical limit.

A defensible report should say:

> The asynchronous design supports overlapping order workflows and removes the
> three-second delay from the HTTP request path. Exact concurrent capacity must
> be established by load testing the deployed GlassFish and PostgreSQL
> environment.

It should not claim “100 concurrent orders” or another exact capacity without
measurement.

## Metrics that should be measured

### Customer-facing metrics

- checkout response time;
- median response time (`p50`);
- slow-request percentiles (`p95` and `p99`);
- HTTP requests per second;
- successful, validation, conflict, and server-error rates.

### Background-processing metrics

- time from `QUEUED` to `PROCESSING`;
- time from `QUEUED` to `COMPLETED`;
- orders completed per second;
- current JMS queue depth;
- age of the oldest queued order;
- redelivery and failure count.

### Resource metrics

- HTTP and EJB pool utilization;
- JDBC pool active/waiting connections;
- PostgreSQL transaction and lock waits;
- CPU, memory, garbage collection, and thread count;
- JMS broker memory and storage use.

The existing `/api/monitoring` endpoint only provides cumulative queued,
completed, and failed counters. It is useful for a demonstration but is not a
complete performance-monitoring system.

## Fair benchmark plan

### 1. Keep environments identical

Run both systems with the same:

- machine or container resources;
- Java version and JVM limits;
- GlassFish configuration;
- PostgreSQL instance and schema size;
- network conditions;
- test dataset.

### 2. Define two different measurements

Do not combine these metrics:

```text
API acceptance latency:
request start -> checkout HTTP response

End-to-end completion latency:
request start -> order reaches COMPLETED
```

The asynchronous system intentionally improves the first metric while final
work continues.

### 3. Warm up before recording

Send warm-up traffic so JVM class loading, JIT compilation, connection creation,
and initial caches do not distort the measured run.

### 4. Test increasing concurrency

Suggested stages:

```text
1, 5, 10, 25, 50, and 100 concurrent virtual users
```

Each stage should run long enough to observe stable behavior. Stop increasing
load when latency, errors, queue growth, or resource exhaustion becomes
unacceptable.

These numbers are test inputs, not promised supported capacity.

### 5. Avoid accidental stock contention

Run two scenarios:

- **throughput scenario:** distribute orders across many products with enough
  stock;
- **contention scenario:** make many shoppers compete for the same low-stock
  product.

The first measures general capacity. The second verifies locking and conflict
behavior. Mixing them makes results difficult to interpret.

### 6. Use separate sessions

Each simulated shopper needs a separate `JSESSIONID` because the cart is
session-associated and stateful. Sharing one cookie makes several virtual users
operate on the same cart and invalidates the test.

### 7. Record all results

For every stage, record:

| Field | Example |
| --- | --- |
| Concurrent users | 25 |
| Test duration | 5 minutes |
| Successful checkouts | measured value |
| HTTP throughput | measured requests/second |
| Checkout p50/p95/p99 | measured milliseconds |
| Completion p50/p95/p99 | measured seconds |
| HTTP 409 count | measured value |
| HTTP 500 count | measured value |
| Maximum queue depth | measured value |
| Maximum JDBC wait | measured value |
| CPU/memory | measured values |

Never replace missing measurements with calculated estimates.

## Small functional concurrency check

The API guide includes a two-shopper test that creates a product with stock one
and launches both checkout requests together. The expected result is:

```text
One request -> HTTP 200 and one order
One request -> HTTP 409 insufficient stock
Final stock -> 0
```

This proves concurrent correctness for one race. It is not a load test and does
not establish maximum throughput.

For performance testing, use k6, JMeter, or Gatling with:

- a dedicated test database;
- unique HTTP sessions;
- controlled concurrency and duration;
- response-time percentile reporting;
- database and GlassFish monitoring;
- cleanup or repeatable seed data.

## Expected bottlenecks in the new design

As load increases, likely bottlenecks include:

1. Product-row lock waits when many orders contain the same products.
2. JDBC connection-pool waits during checkout or timer completion.
3. PostgreSQL write throughput for orders and stock.
4. JMS broker enqueue/delivery throughput.
5. EJB timer and asynchronous executor saturation.
6. HTTP or EJB pool saturation.
7. Memory pressure from queued work and active sessions.

Moving work to a queue changes where waiting occurs. It does not remove all
waiting or resource limits.

## Reliability and performance tradeoffs

### Faster response versus final completion

A fast checkout response means “the order was accepted and queued,” not “all
order work is finished.” The UI must display status transitions clearly.

### Queue durability

JMS can improve resilience, but delivery guarantees depend on broker and
transaction configuration. Production systems also need retry limits,
idempotent processing, dead-letter handling, and monitoring.

### Demonstration timer

The current timer is non-persistent:

```java
new TimerConfig(orderId, false)
```

It is suitable for demonstrating asynchronous state changes, not durable
production fulfilment. A server restart can lose an outstanding non-persistent
timer.

### In-memory metrics

`SystemMetrics` resets at restart and exists independently on each server node.
Production performance data should be exported to a durable metrics platform.

## Comparison table

| Area | Legacy serialized flow | New asynchronous flow |
| --- | --- | --- |
| Checkout request | Waits for full slow processing | Returns after save and enqueue |
| Slow operation | Blocks request/worker | Scheduled outside request path |
| Simultaneous arrivals | Wait in a serialized line | Can be accepted concurrently |
| Burst handling | Request backlog | JMS backlog |
| Customer latency | Grows with queue position | Mostly database and enqueue time |
| One-worker throughput at 3 s | About 0.33 orders/s | Not determined by the 3 s timer alone |
| Stock correctness | Depends on implementation | Protected by database row locks |
| Failure isolation | Slow dependency affects HTTP request | Queue separates acceptance and processing |
| Capacity limit | Serialized worker and request timeout | Pool, database, broker, and external limits |
| Exact capacity known from code? | No | No |

## Report-ready conclusion

> The legacy design serializes complete order processing, so a three-second
> operation limits one worker to approximately 0.33 orders per second and makes
> later customers wait in sequence. TechMart shortens the synchronous path to
> validation, inventory reservation, persistence, and JMS enqueueing. The MDB
> then schedules completion without sleeping a worker thread. Under sufficient
> capacity, multiple orders can overlap the three-second delay, substantially
> reducing customer-visible latency and batch completion time. Database row
> locks still serialize conflicting purchases to prevent overselling. The exact
> supported concurrency cannot be inferred from source code and must be measured
> through controlled load testing of GlassFish, PostgreSQL, and JMS.

## Key mental model

```text
Legacy:
Customers wait while one worker performs the entire order.

New:
Customers wait only until the order is safely accepted.
The queue and container-managed workers continue processing in the background.

Performance claim:
The design enables concurrency; a benchmark determines the actual capacity.
```

