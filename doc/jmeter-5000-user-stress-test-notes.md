# JMeter 5000-User Stress Test Notes

This document explains the importance, risks, setup, and expected results for
the 5000-user registered-user JMeter plan:

```text
doc/techmart-register-5000-users-existing-product-jmeter.jmx
```

## What this test proves

This test is designed to stress the full checkout path, not only one endpoint.
It creates 5000 real users, gives each user a separate HTTP session and cart,
adds the same existing product to every cart, and releases all checkout requests
together.

It checks whether TechMart can protect product stock when many different users
try to buy the same product at the same time.

The most important correctness rule is:

```text
successful checkouts must never exceed starting stock
```

For example:

```text
starting stock = 5000 -> expected 5000 HTTP 200 and 0 HTTP 409
starting stock = 3000 -> expected 3000 HTTP 200 and 2000 HTTP 409
starting stock = 100  -> expected 100 HTTP 200 and 4900 HTTP 409
```

The `409 Conflict` responses are not failures in this test. They are expected
after stock is exhausted.

## Why this test is important

Small tests can prove that the API works under normal usage. This stress test
checks behavior under extreme contention, where many users try to purchase the
same inventory at the same time.

This matters because checkout is a critical business transaction. A concurrency
bug here can cause:

- overselling products;
- negative stock values;
- duplicate orders beyond available inventory;
- failed or stuck transactions;
- database lock contention;
- server thread exhaustion;
- slow checkout responses for real customers.

The test helps confirm that the pessimistic stock locking in the order flow is
working under pressure.

## What this test creates

Running the plan creates real records and sessions:

```text
5000 new user accounts
5000 login/session cookies
5000 separate stateful carts
5000 cart item additions
5000 checkout attempts
many purchase orders, depending on available stock
```

The generated users have usernames like:

```text
jmeter<timestamp>_<thread-number>
```

Run this only against a disposable development database or a database that you
are comfortable cleaning afterward.

## Before running

Confirm these are running:

```text
PostgreSQL
GlassFish
TechMart deployment
JMS destination and order processor
```

Confirm the API works with a small test first:

```text
doc/techmart-api-jmeter.jmx
```

Then confirm registered-user concurrency with a smaller test:

```text
doc/techmart-register-50-users-existing-product-jmeter.jmx
doc/techmart-register-500-users-existing-product-jmeter.jmx
```

Do not start with the 5000-user plan. If 50 or 500 users fail, 5000 users will
only make the cause harder to isolate.

## JMeter plan settings

The 5000-user plan uses:

```text
concurrentUsers = 5000
thread ramp-up  = 300 seconds
sync group size = 5000
sync timeout    = 900 seconds
```

The ramp-up gives JMeter and the application time to register users and prepare
carts before all checkout requests are released together.

The synchronization timer waits until all 5000 users reach checkout. If not all
users arrive within 900 seconds, the timer releases waiting threads anyway. If
that happens, the result is not a clean 5000-user simultaneous checkout test.

## Product selection

Before running, set `productId` in **Register 5000 Users Variables**.

Choose an existing product with stock above `0`.

Avoid products that already show:

```text
0 in stock
```

The test reads the selected product's starting stock before checkout and uses
that value to calculate the expected number of `200` and `409` responses.

## Expected result

At the end, inspect:

```text
03A Assert Expected Success And Conflict Counts
```

The response data should show:

```text
Expected HTTP 200=<min(5000, starting stock)>
Expected HTTP 409=<5000 - expected 200>
Actual HTTP 200=<actual success count>
Actual HTTP 409=<actual conflict count>
other=<unexpected status count>
```

The sampler should be green when:

```text
actual HTTP 200 == expected HTTP 200
actual HTTP 409 == expected HTTP 409
other == 0
```

## Dangerous results

These results need investigation:

| Result | Meaning |
| --- | --- |
| More `200` responses than starting stock | Possible overselling bug |
| Product stock below `0` | Serious stock consistency bug |
| Many `500` responses | Server, database, JMS, or transaction failure |
| Many `401` responses | Session or registration failure |
| Many connection errors | Server, JMeter, or OS resource limit reached |
| Sync timer releases early | Not all 5000 users reached checkout in time |

## Tuning areas

This test can exceed default local machine limits. If it fails because of load
rather than application correctness, tune gradually.

### JMeter

Increase JMeter heap before launching:

```bash
export HEAP="-Xms2g -Xmx6g"
jmeter
```

If the GUI becomes slow, run JMeter in non-GUI mode:

```bash
jmeter -n \
  -t doc/techmart-register-5000-users-existing-product-jmeter.jmx \
  -l /tmp/techmart-5000-results.jtl \
  -e -o /tmp/techmart-5000-report
```

Use the GUI for building and debugging plans. Use non-GUI mode for large runs.

### GlassFish

Watch for:

```text
HTTP thread pool exhaustion
JDBC connection pool exhaustion
transaction timeouts
EJB invocation failures
JMS/MDB processing delays
OutOfMemoryError
```

Potential tuning areas:

```text
JVM heap
HTTP listener thread pool
JDBC connection pool size
transaction timeout
JMS resources
MDB pool size
```

### PostgreSQL

Watch for:

```text
too many connections
slow row-lock waits
deadlocks
long-running transactions
high CPU or disk I/O
```

Potential tuning areas:

```text
max_connections
shared_buffers
work_mem
checkpoint settings
connection pool size in GlassFish
```

Do not simply increase every value. Increase one bottleneck at a time and rerun
the smaller 50/500-user plans after changes.

## Cleanup

The test creates many users and orders. For repeated testing, use one of these
approaches:

- run against a disposable database;
- restore the database from a clean backup after each run;
- delete generated `jmeter...` users and related test orders if your schema and
  foreign keys allow safe cleanup.

For coursework or demos, a disposable database is the safest approach.

## Recommended run order

Use this order when testing:

```text
1. Functional API plan
2. 2-user stock-1 concurrency plan
3. 50 registered users plan
4. 500 registered users plan
5. 5000 registered users plan
```

This makes failures easier to diagnose. A 5000-user failure is useful only after
the smaller plans are already passing.

