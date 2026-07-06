# Test Report Summary

| Field | Value |
| --- | --- |
| Project Name | BCD I Assignment - TechMart Jakarta EE Prototype |
| Test Report ID | TR-BCDI-001 |
| Prepared By | [Student Name] |
| Date | 06/07/2026 |
| Version | v1.0 |
| Instructor | [Instructor Name] |
| Environment | Local development server: IntelliJ IDEA, Eclipse GlassFish 7.1, PostgreSQL localhost, Java 21 |

## Introduction

This report summarizes functional API testing for the TechMart Jakarta EE
e-commerce prototype. The project demonstrates enterprise Java features such as
JAX-RS REST APIs, EJB services, CDI/Jakarta dependency injection, JPA
persistence, JMS messaging, MDB asynchronous order processing, and HTTP
session-based authentication.

The purpose of this test plan is to confirm that the main user journey works
correctly: authentication, product listing, stateful cart operations, checkout,
asynchronous order processing, metrics, and JNDI/EJB verification.

## Objectives

- Verify that public endpoints such as product listing and login work correctly.
- Verify that protected endpoints reject unauthenticated requests.
- Confirm that login creates a valid `JSESSIONID` session.
- Confirm that the stateful shopping cart is connected to the user session.
- Verify that checkout creates an order and triggers JMS/MDB asynchronous
  processing.
- Verify that monitoring and JNDI demonstration endpoints respond correctly.

## Test Configuration

| Item | Value |
| --- | --- |
| IDE | IntelliJ IDEA |
| Application Server | Eclipse GlassFish 7.1 |
| Java Version | Java 21 |
| Database | PostgreSQL on localhost |
| Messaging Broker | GlassFish built-in JMS broker, `OrderQueue` |
| Testing Tools | Apache JMeter 5.6.3, curl, browser |
| Application URL | `http://localhost:8080/techmart` |
| API Base URL | `http://localhost:8080/techmart/api` |
| JMeter Plan | `doc/techmart-api-jmeter.jmx` |

## Test Items (Modules to be Tested)

| Module Name | Description |
| --- | --- |
| User Module | Registers users, authenticates login, logout, and current session checks |
| Product Module | Lists product catalog and product stock |
| Shopping Cart Module | Maintains a stateful cart per HTTP session |
| Order Module | Creates purchase orders and reserves inventory |
| JMS/MDB Module | Queues orders and processes them asynchronously |
| Monitoring Module | Reports in-memory order processing metrics |
| JNDI/EJB Module | Confirms EJB dependency injection and manual JNDI lookup |
| Error Handling Module | Returns expected JSON errors for validation, authorization, and conflicts |

## Test Cases Executed

| TC ID | Description | Input | Expected Output | Actual Result | Status | Remarks |
| --- | --- | --- | --- | --- | --- | --- |
| TC1 | Public product listing | `GET /products` | HTTP `200`, JSON product list | Products returned | Pass | Public catalog accessible |
| TC2 | Valid login | `POST /auth/login` with demo credentials | HTTP `200`, authenticated user JSON | Login successful | Pass | `JSESSIONID` session created |
| TC3 | Current session after login | `GET /auth/me` with cookie | HTTP `200`, `authenticated=true` | Authenticated session returned | Pass | Cookie manager required in JMeter |
| TC4 | View empty cart | `GET /cart` with cookie | HTTP `200`, empty cart JSON | Cart returned | Pass | Cart belongs to session |
| TC5 | Add product to cart | `POST /cart/items/{id}?quantity=1` | HTTP `200`, cart contains item | Item added | Pass | Product must have stock |
| TC6 | Checkout cart | `POST /cart/checkout` | HTTP `200`, order status `QUEUED` | Order created | Pass | Checkout clears successful cart |
| TC7 | List orders immediately | `GET /orders` | HTTP `200`, order list | Orders returned | Pass | Order may initially be `QUEUED` |
| TC8 | List orders after wait | Wait 4 seconds, then `GET /orders` | Order becomes `COMPLETED` | Order status updated | Pass | MDB/timer processing verified |
| TC9 | Monitoring endpoint | `GET /monitoring` | HTTP `200`, metrics JSON | Metrics returned | Pass | In-memory counters visible |
| TC10 | JNDI endpoint | `GET /jndi` | HTTP `200`, matching counts | JNDI response returned | Pass | DI and lookup verified |
| TC11 | Logout | `POST /auth/logout` | HTTP `200`, `authenticated=false` | Logout successful | Pass | Session invalidated |
| TC12 | Protected access without login | `GET /cart` without cookie | HTTP `401` | Unauthorized response | Pass | Authentication filter verified |

## Performance Testing Plan

| Metric | Description | Tool | Expected Result |
| --- | --- | --- | --- |
| API Response Time | Time taken by normal API calls | JMeter | Functional API calls complete without timeout |
| Login Request | Time taken to authenticate user | JMeter | Login returns HTTP `200` |
| Checkout Request | Time taken to create an order | JMeter | Checkout returns HTTP `200` for valid cart |
| Asynchronous Completion | Time for order to move to completed state | JMeter wait and order check | Order completes after approximately 4 seconds |
| Concurrent Users | Number of users supported simultaneously | JMeter | Covered in separate concurrency reports |

## Performance Testing Scenarios

| Scenario ID | Description | Test Steps | Expected Result | Tool |
| --- | --- | --- | --- | --- |
| PT001 | Measure product API response | Run `GET /products` | HTTP `200`, JSON response | JMeter |
| PT002 | Measure login API response | Run `POST /auth/login` | HTTP `200`, authenticated user | JMeter |
| PT003 | Measure checkout flow | Login, add cart item, checkout | Order created successfully | JMeter |
| PT004 | Measure asynchronous order completion | Checkout, wait 4 seconds, list orders | Order status becomes `COMPLETED` | JMeter |

## Scalability Testing Plan

| Test Aspect | Description | Expected Result | Tool |
| --- | --- | --- | --- |
| Session Growth | Increase number of logged-in sessions | Each session receives an independent cart | JMeter |
| Checkout Contention | Multiple sessions attempt checkout | Stock remains consistent | JMeter |
| JMS Processing | Multiple orders enter queue | Orders are processed asynchronously | JMeter, GlassFish logs |

## Scalability Testing Scenarios

| Scenario ID | Description | Expected Result | Status |
| --- | --- | --- | --- |
| SC001 | Two users checking out one stock-1 product | One success, one conflict | Covered in TR-BCDI-002 |
| SC002 | 50 users checking out same product | Success count does not exceed stock | Covered in TR-BCDI-002 |
| SC003 | 5000 registered users checking out same product | Success count does not exceed stock | Covered in TR-BCDI-003 |

## Defect Log (if applicable)

| ID | Description | Severity | Status | Resolution |
| --- | --- | --- | --- | --- |
| D01 | No functional defect recorded during basic API flow | N/A | N/A | N/A |

## Screenshots of Test Results

### Screenshot for PT001 - Product API Result

Insert screenshot from JMeter **View Results Tree** showing `01 Public - List Products`.

### Screenshot for PT002 - Login Result

Insert screenshot from JMeter **View Results Tree** showing `02 Login`.

### Screenshot for PT003 - Checkout Result

Insert screenshot from JMeter **View Results Tree** showing `06 Checkout`.

## Observations & Recommendations

- The application relies on `JSESSIONID`; JMeter must use an HTTP Cookie Manager.
- Login request bodies must be sent as JSON using the Body Data tab.
- The cart is stateful and belongs to the current HTTP session.
- The order completion flow is asynchronous, so the test includes a wait before
  checking final order status.
- Future testing should include repeated runs, negative validation tests, and
  non-GUI JMeter execution for larger loads.

## Conclusion

The functional API test confirms that the TechMart prototype meets the main
functional expectations for authentication, product catalog, cart, checkout,
order processing, monitoring, and EJB/JNDI verification in a local development
environment.

