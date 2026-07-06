# Test Report Summary

| Field | Value |
| --- | --- |
| Project Name | BCD I Assignment - TechMart Jakarta EE Prototype |
| Test Report ID | TR-BCDI-002 |
| Prepared By | [Student Name] |
| Date | 06/07/2026 |
| Version | v1.0 |
| Instructor | [Instructor Name] |
| Environment | Local development server: IntelliJ IDEA, Eclipse GlassFish 7.1, PostgreSQL localhost, Java 21 |

## Introduction

This report covers concurrency and performance-oriented JMeter tests for the
TechMart checkout workflow. The tests focus on verifying that simultaneous
users cannot oversell the same product and that each user maintains a separate
HTTP session and stateful shopping cart.

The project uses EJB services for catalog and order logic, a stateful EJB for
cart state, JPA pessimistic locking for inventory consistency, and JMS/MDB for
asynchronous order processing.

## Objectives

- Verify that concurrent checkout does not create more successful orders than
  available stock.
- Verify that multiple browser sessions use separate stateful carts.
- Verify that `409 Conflict` is returned when stock is exhausted.
- Confirm that JMeter can simulate concurrent sessions using independent
  `JSESSIONID` cookies.
- Provide repeatable JMeter plans for 2-user, 50-user, and 500-user scenarios.

## Test Configuration

| Item | Value |
| --- | --- |
| IDE | IntelliJ IDEA |
| Application Server | Eclipse GlassFish 7.1 |
| Java Version | Java 21 |
| Database | PostgreSQL on localhost |
| Messaging Broker | GlassFish built-in JMS broker, `OrderQueue` |
| Testing Tools | Apache JMeter 5.6.3 |
| API Base URL | `http://localhost:8080/techmart/api` |
| JMeter Plans | `doc/techmart-concurrent-orders-jmeter.jmx`, `doc/techmart-existing-product-50-users-jmeter.jmx`, `doc/techmart-register-50-users-existing-product-jmeter.jmx`, `doc/techmart-register-500-users-existing-product-jmeter.jmx` |

## Test Items (Modules to be Tested)

| Module Name | Description |
| --- | --- |
| Registration Module | Creates unique users for registered-user concurrency tests |
| Login Module | Authenticates users and starts sessions |
| Shopping Cart Module | Maintains independent carts for each user/session |
| Product Inventory Module | Tracks stock quantity and prevents invalid stock updates |
| Checkout Module | Reserves stock and creates orders transactionally |
| Order Processing Module | Sends orders to JMS and processes them asynchronously |
| Error Handling Module | Returns `409 Conflict` when stock is exhausted |

## Test Cases Executed

| TC ID | Description | Input | Expected Output | Actual Result | Status | Remarks |
| --- | --- | --- | --- | --- | --- | --- |
| TC1 | Two-session stock-1 checkout | Two sessions buy one stock-1 product | One HTTP `200`, one HTTP `409` | To be captured after run | Pending Evidence | Plan: `techmart-concurrent-orders-jmeter.jmx` |
| TC2 | Existing product, 50 sessions | 50 sessions buy same existing product | `200` count equals `min(50, stock)`, rest `409` | To be captured after run | Pending Evidence | Plan: `techmart-existing-product-50-users-jmeter.jmx` |
| TC3 | Register 50 users and checkout | 50 new users buy same product | `200` count equals `min(50, stock)`, rest `409` | To be captured after run | Pending Evidence | Creates real users |
| TC4 | Register 500 users and checkout | 500 new users buy same product | `200` count equals `min(500, stock)`, rest `409` | To be captured after run | Pending Evidence | Requires stronger local resources |
| TC5 | Cookie/session isolation | Each JMeter thread uses separate session | Separate carts per thread | To be captured after run | Pending Evidence | HTTP Cookie Manager required |

## Performance Testing Plan

| Metric | Description | Tool | Expected Result |
| --- | --- | --- | --- |
| Concurrent Checkout Correctness | Number of successful checkouts compared with starting stock | JMeter | Successful checkouts must not exceed stock |
| Conflict Handling | Number of failed checkouts after stock exhaustion | JMeter | Remaining users receive HTTP `409` |
| Registration Throughput | Ability to create many users | JMeter | Unique users created without duplicate conflicts |
| Session Handling | Ability to maintain many independent sessions | JMeter | Each thread keeps its own `JSESSIONID` |
| Order Processing | Ability to queue/process successful orders | JMeter, monitoring endpoint | Orders move through asynchronous processing |

## Performance Testing Scenarios

| Scenario ID | Description | Test Steps | Expected Result | Tool |
| --- | --- | --- | --- | --- |
| PT001 | Stock-1 concurrency proof | Create stock-1 product, add to two carts, checkout together | One `200`, one `409` | JMeter |
| PT002 | Existing product with 50 sessions | Select existing product, run 50 sessions | Success count does not exceed stock | JMeter |
| PT003 | 50 registered users | Register 50 unique users, add product, checkout together | Expected `200`/`409` count | JMeter |
| PT004 | 500 registered users | Register 500 unique users, add product, checkout together | Expected `200`/`409` count | JMeter |

## Scalability Testing Plan

| Test Aspect | Description | Expected Result | Tool |
| --- | --- | --- | --- |
| User Load Growth | Increase users from 2 to 50 to 500 | System preserves stock correctness | JMeter |
| Registration Growth | Increase number of unique registered users | No duplicate account errors due to generated usernames | JMeter |
| Checkout Contention | Many users checkout same product | No overselling, no negative stock | JMeter |
| Session Scaling | Many sessions/carts at once | Sessions remain isolated | JMeter |

## Scalability Testing Scenarios

| Scenario ID | Description | Expected Result | Status |
| --- | --- | --- | --- |
| SC001 | 2 users checkout stock-1 product | One success and one conflict | Ready to Run |
| SC002 | 50 sessions checkout same existing product | Success count does not exceed stock | Ready to Run |
| SC003 | 50 newly registered users checkout same existing product | Success count does not exceed stock | Ready to Run |
| SC004 | 500 newly registered users checkout same existing product | Success count does not exceed stock | Ready to Run |

## Defect Log (if applicable)

| ID | Description | Severity | Status | Resolution |
| --- | --- | --- | --- | --- |
| D01 | Overselling detected | Critical | Not Observed | JPA pessimistic locking expected to prevent this |
| D02 | JMeter `401` after login | Major | Configuration Risk | Use HTTP Cookie Manager and verify registration/login response |
| D03 | Sync timer releases before all users arrive | Medium | Configuration Risk | Increase timeout or reduce thread count |

## Screenshots of Test Results

### Screenshot for PT001 - Two-User Concurrent Checkout

Insert screenshot showing one checkout response with HTTP `200` and one with
HTTP `409`.

### Screenshot for PT003 - 50 Registered Users

Insert screenshot showing `03A Assert Expected Success And Conflict Counts`.

### Screenshot for PT004 - 500 Registered Users

Insert screenshot showing JMeter Summary Report and final assertion sampler.

## Observations & Recommendations

- HTTP `409` is expected after stock is exhausted and should be treated as a
  successful business result for concurrency testing.
- The number of HTTP `200` checkout responses must never exceed the selected
  product's starting stock.
- Registered-user tests create real database rows and should be run against a
  disposable database.
- For larger tests, use JMeter non-GUI mode and increase JMeter heap.
- If 50 users fail, do not continue to 500 users until the root cause is fixed.

## Conclusion

The concurrency test design verifies the most important checkout correctness
rule: simultaneous users must not be able to buy more items than the available
stock. The JMeter plans provide repeatable scenarios for validating session
isolation, cart state, registration, checkout locking, and expected conflict
handling.

