# Test Report Summary

| Field | Value |
| --- | --- |
| Project Name | BCD I Assignment - TechMart Jakarta EE Prototype |
| Test Report ID | TR-BCDI-003 |
| Prepared By | [Student Name] |
| Date | 06/07/2026 |
| Version | v1.0 |
| Instructor | [Instructor Name] |
| Environment | Local development/test server: IntelliJ IDEA, Eclipse GlassFish 7.1, PostgreSQL localhost, Java 21 |

## Introduction

This report documents the high-load registered-user stress testing plan for the
TechMart checkout workflow. The stress test is executed in stages, including
1500 users as an intermediate load and 5000 users as the final maximum-load
scenario.

Each scenario creates unique users, gives each user a separate authenticated
session and stateful shopping cart, and releases all checkout requests together
against the same existing product.

The purpose is to evaluate stock consistency, transaction handling, session
scaling, and infrastructure limits under heavy concurrent checkout load.

## Objectives

- Register 1500 and 5000 unique users through the public registration API.
- Maintain separate HTTP sessions and shopping carts for every registered user.
- Add the same existing product to every user's cart.
- Execute 1500-user and 5000-user checkout bursts.
- Verify that successful checkout count never exceeds the product's starting
  stock.
- Identify infrastructure limits in JMeter, GlassFish, PostgreSQL, JMS, and JVM
  memory.

## Test Configuration

| Item | Value |
| --- | --- |
| IDE | IntelliJ IDEA |
| Application Server | Eclipse GlassFish 7.1 |
| Java Version | Java 21 |
| Database | PostgreSQL on localhost |
| Messaging Broker | GlassFish built-in JMS broker, `OrderQueue` |
| Testing Tools | Apache JMeter 5.6.3 |
| JMeter Plans | `doc/techmart-register-1500-users-existing-product-jmeter.jmx`, `doc/techmart-register-5000-users-existing-product-jmeter.jmx` |
| Supporting Notes | `doc/jmeter-5000-user-stress-test-notes.md` |
| 1500-User Thread Count | 1500 |
| 1500-User Ramp-Up | 120 seconds |
| 1500-User Synchronization Group Size | 1500 |
| 1500-User Synchronization Timeout | 600 seconds |
| 5000-User Thread Count | 5000 |
| 5000-User Ramp-Up | 300 seconds |
| 5000-User Synchronization Group Size | 5000 |
| 5000-User Synchronization Timeout | 900 seconds |

## Test Items (Modules to be Tested)

| Module Name | Description |
| --- | --- |
| Registration Module | Creates 1500 or 5000 unique users depending on selected JMeter plan |
| Authentication Module | Starts authenticated sessions after registration |
| Stateful Cart Module | Stores each user's cart independently |
| Product Inventory Module | Tracks selected product stock |
| Checkout Module | Performs transactional inventory reservation |
| JPA Locking | Prevents overselling during concurrent checkout |
| JMS/MDB Module | Queues and processes successful orders asynchronously |
| Monitoring Module | Reports order queue/completion counters |
| Infrastructure | Tests limits of JMeter, GlassFish, JVM, PostgreSQL, and JMS resources |

## Test Cases Executed

| TC ID | Description | Input | Expected Output | Actual Result | Status | Remarks |
| --- | --- | --- | --- | --- | --- | --- |
| TC1 | Read selected product stock | `GET /products`, selected `productId` | Product exists with stock above `0` | To be captured after run | Pending Execution | Test stops if stock is `0` |
| TC2 | Register 1500 unique users | 1500 generated usernames/emails | All users registered or clear error shown | To be captured after run | Pending Execution | Intermediate stress plan |
| TC3 | Add product to 1500 carts | `POST /cart/items/{productId}?quantity=1` | Product added to each user cart | To be captured after run | Pending Execution | Each thread uses own session |
| TC4 | Synchronize 1500 checkouts | Sync timer waits for all users | Checkout requests released together | To be captured after run | Pending Execution | Timeout is 600 seconds |
| TC5 | Verify 1500-user checkout result counts | Final assertion sampler | HTTP `200` equals `min(1500, stock)`, remaining are `409` | To be captured after run | Pending Execution | `other` count must be `0` |
| TC6 | Register 5000 unique users | 5000 generated usernames/emails | All users registered or clear error shown | To be captured after run | Pending Execution | Maximum stress plan |
| TC7 | Add product to 5000 carts | `POST /cart/items/{productId}?quantity=1` | Product added to each user cart | To be captured after run | Pending Execution | Each thread uses own session |
| TC8 | Synchronize 5000 checkouts | Sync timer waits for all users | Checkout requests released together | To be captured after run | Pending Execution | Timeout is 900 seconds |
| TC9 | Verify 5000-user checkout result counts | Final assertion sampler | HTTP `200` equals `min(5000, stock)`, remaining are `409` | To be captured after run | Pending Execution | `other` count must be `0` |

## Performance Testing Plan

| Metric | Description | Tool | Expected Result |
| --- | --- | --- | --- |
| Registration Load | Ability to create 1500 and 5000 users | JMeter | No duplicate username conflicts |
| Session Load | Ability to maintain 1500 and 5000 sessions | JMeter, GlassFish logs | Sessions remain independent |
| Checkout Burst | 1500 and 5000 checkout requests released together | JMeter | Successful orders do not exceed stock |
| Conflict Handling | Checkout after stock exhaustion | JMeter | HTTP `409 Conflict` |
| Server Stability | Application remains responsive | GlassFish logs, JMeter | No unhandled crashes |
| Database Stability | PostgreSQL handles locks and transactions | PostgreSQL logs | No negative stock or deadlock failure |

## Performance Testing Scenarios

| Scenario ID | Description | Test Steps | Expected Result | Tool |
| --- | --- | --- | --- | --- |
| PT001 | 1500 user registration load | Run registration step for 1500 threads | Users created with unique usernames | JMeter |
| PT002 | 1500 synchronized checkouts | Release all 1500 checkout requests together | Success count does not exceed starting stock | JMeter |
| PT003 | 5000 user registration load | Run registration step for 5000 threads | Users created with unique usernames | JMeter |
| PT004 | 5000 stateful cart load | Add selected product to all carts | Each cart contains one item | JMeter |
| PT005 | 5000 synchronized checkouts | Release all checkout requests together | Success count does not exceed starting stock | JMeter |
| PT006 | Verify final counts | Inspect final assertion sampler | Expected and actual counts match | JMeter |

## Scalability Testing Plan

| Test Aspect | Description | Expected Result | Tool |
| --- | --- | --- | --- |
| User Load Growth | Increase registered users from 500 to 1500 to 5000 | System handles load or exposes resource bottleneck | JMeter |
| Database Contention | Many transactions compete for same product row | Pessimistic locking prevents overselling | PostgreSQL, JMeter |
| Thread Pool Pressure | Many requests hit GlassFish together | Server avoids uncontrolled failure | GlassFish logs |
| JMS Pressure | Many successful orders enter queue | MDB processes orders asynchronously | Monitoring endpoint, logs |

## Scalability Testing Scenarios

| Scenario ID | Description | Expected Result | Status |
| --- | --- | --- | --- |
| SC001 | 50 registered users checkout same product | Correct `200`/`409` count | Recommended before this test |
| SC002 | 500 registered users checkout same product | Correct `200`/`409` count | Recommended before this test |
| SC003 | 1500 registered users checkout same product | Correct `200`/`409` count, no overselling | Planned |
| SC004 | 5000 registered users checkout same product | Correct `200`/`409` count, no overselling | Planned |

## Defect Log (if applicable)

| ID | Description | Severity | Status | Resolution |
| --- | --- | --- | --- | --- |
| D01 | Successful checkout count exceeds starting stock | Critical | Not Tested | Investigate checkout transaction locking |
| D02 | Product stock becomes negative | Critical | Not Tested | Investigate JPA locking and stock update logic |
| D03 | Many HTTP `500` responses | High | Not Tested | Check GlassFish, PostgreSQL, transaction, and JMS logs |
| D04 | JMeter out-of-memory or GUI freeze | Medium | Known Risk | Run non-GUI mode and increase JMeter heap |
| D05 | Sync timer releases early | Medium | Known Risk | Increase timeout or reduce thread count |

## Screenshots of Test Results

### Screenshot for PT001 - 1500 Registration Load

Insert screenshot from JMeter Summary Report showing `02B Register Unique User`
from the 1500-user plan.

### Screenshot for PT002 - 1500 Checkout Burst

Insert screenshot from JMeter Summary Report showing `02E Checkout Same Existing
Product` from the 1500-user plan.

### Screenshot for PT003 - 5000 Registration Load

Insert screenshot from JMeter Summary Report showing `02B Register Unique User`.

### Screenshot for PT005 - 5000 Checkout Burst

Insert screenshot from JMeter Summary Report showing `02E Checkout Same Existing Product`.

### Screenshot for PT006 - Final Assertion

Insert screenshot from `03A Assert Expected Success And Conflict Counts` showing
expected and actual `200`/`409` counts.

## Observations & Recommendations

- This is a stress test, not a first functional test. Run 50-user, 500-user,
  and 1500-user plans before attempting the 5000-user test.
- The 1500-user test creates 1500 real users. The 5000-user test creates 5000
  real users. Both should run only on a disposable development database.
- JMeter GUI mode may become slow or unstable. Non-GUI mode is recommended for
  the final run.
- Tune JMeter heap, GlassFish JVM heap, HTTP thread pools, JDBC connection pool,
  PostgreSQL connection limits, and transaction timeout if resource failures
  occur.
- HTTP `409` responses are expected after stock is exhausted. They indicate
  correct business conflict handling, not a test failure.
- Any result where HTTP `200` count is greater than starting stock is a serious
  concurrency defect.

## Conclusion

The 1500-user and 5000-user stress tests are designed to validate the TechMart
checkout path under heavy and extreme concurrency. The system should be
considered correct only if the number of successful checkouts never exceeds the
selected product's starting stock and all remaining checkout attempts return
controlled conflict responses instead of causing overselling, negative stock, or
uncontrolled server errors.
