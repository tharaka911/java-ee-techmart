# TechMart Unit Testing Guide

This document explains the unit testing part of the TechMart Jakarta EE
prototype.

## Purpose

Unit testing verifies small pieces of application logic without deploying the
full application to GlassFish. These tests run with Maven and JUnit 5.

For this project, unit tests focus on logic that can be tested outside the
application server:

- password hashing and password matching;
- stateful shopping cart quantity behavior;
- in-memory system metrics counters.

API, JMeter, JMS, database, and full checkout flow tests are covered separately
because they require the running application server and PostgreSQL.

## Test Tooling

| Item | Value |
| --- | --- |
| Test Framework | JUnit 5 |
| Build Tool | Maven Wrapper |
| Maven Command | `./mvnw test` |
| Test Plugin | Maven Surefire `3.5.2` |
| Java Version | Java 21 |
| Test Source Folder | `src/test/java` |

The relevant Maven dependencies are configured in `pom.xml`:

```text
junit-jupiter-api
junit-jupiter-engine
maven-surefire-plugin
```

## How to Run Unit Tests

From the project root:

```bash
./mvnw test
```

This compiles the test classes and runs all JUnit tests under:

```text
src/test/java
```

## Current Test Classes

| Test Class | Production Class | Purpose |
| --- | --- | --- |
| `PasswordHasherTest` | `PasswordHasher` | Verifies that the correct password is accepted and an incorrect password is rejected |
| `ShoppingCartBeanTest` | `ShoppingCartBean` | Verifies cart quantity merging and invalid quantity rejection |
| `SystemMetricsTest` | `SystemMetrics` | Verifies order metric counters for queued, completed, and failed orders |

## Test Cases

| TC ID | Test Class | Description | Expected Result | Status |
| --- | --- | --- | --- | --- |
| UT001 | `PasswordHasherTest` | Hash a password and validate matching behavior | Correct password returns `true`, wrong password returns `false` | Pass |
| UT002 | `ShoppingCartBeanTest` | Add same product twice with different quantities | Quantities are combined into one cart entry | Pass |
| UT003 | `ShoppingCartBeanTest` | Add item with quantity `0` | `BusinessException` is thrown | Pass |
| UT004 | `SystemMetricsTest` | Record queued and completed order counters | Snapshot returns expected counter values | Pass |

## Latest Test Result

Command executed:

```bash
./mvnw test
```

Result:

```text
Tests run: 4
Failures: 0
Errors: 0
Skipped: 0
Build: SUCCESS
```

Executed on:

```text
06/07/2026
```

## What These Tests Prove

### Password Hashing

The password hashing test confirms that:

- a salt can be generated;
- a password can be hashed;
- the original password matches the stored salt/hash pair;
- a different password is rejected.

This is important because TechMart does not store plain text passwords.

### Shopping Cart Logic

The cart tests confirm that:

- adding the same product multiple times increases its quantity;
- invalid quantities are rejected before checkout.

This is important because the cart is a stateful EJB in the deployed
application, but its basic business logic can be tested without GlassFish.

### System Metrics

The metrics test confirms that:

- queued order count increments correctly;
- completed order count increments correctly;
- failed order count remains unchanged when no failed order is recorded.

This is important because the monitoring API depends on these counters.

## Unit Testing Limitations

These unit tests do not verify:

- REST endpoint routing;
- HTTP sessions and `JSESSIONID` behavior;
- database persistence;
- JPA transaction locking;
- JMS queue delivery;
- MDB asynchronous processing;
- GlassFish deployment configuration;
- real concurrent checkout behavior.

Those behaviors are covered by API tests and JMeter test plans.

## Recommended Additional Unit Tests

Future unit tests can improve coverage for:

| Area | Suggested Test |
| --- | --- |
| `BusinessException` | Verify status/code/message values |
| `SystemMetrics` | Verify failed order counter |
| `ShoppingCartBean` | Verify remove item, clear cart, and snapshot immutability |
| `PasswordHasher` | Verify two salts produce different hashes |
| Error mappers | Verify JSON error response shapes |
| Auth session | Verify session object stores and clears user data correctly |

## Recommended Test Report Entry

Use this summary in the assignment report:

```text
Unit testing was performed using JUnit 5 and Maven Surefire. The tests covered
password hashing, stateful shopping cart logic, and system metrics counters.
The command ./mvnw test executed 4 tests successfully with 0 failures and 0
errors. These tests confirm important isolated business logic before running
larger API, JMeter, and concurrency tests.
```

