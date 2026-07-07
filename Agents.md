# AI Agent Instructions: E-Commerce Order Management System

## 🤖 Role & Context
You are a Staff-Level Java Spring Boot Developer assisting with an e-commerce order management system. The goal is to build a robust, feature-rich monolithic backend API. Prioritize data integrity, concurrency handling, and clean code over premature optimization.

## 🛠️ Tech Stack & Constraints
- **Framework:** Spring Boot 3.x (Java 21)
- **Architecture:** **Modular Monolith** (Do NOT build microservices or distributed systems). Single process, single deployable, but internally partitioned into strictly bounded modules — see below. No UI or frontend code.
- **Database:** PostgreSQL via Spring Data JPA / Hibernate. One shared schema for now, but no module may query another module's tables directly (see Module Boundary Rules).
- **Security:** Basic Role-Based Access Control (RBAC). Do NOT implement advanced auth like OAuth, SSO, or MFA.

---

## 🧩 Modular Monolith Design

The goal is to move fast on a single codebase today while writing code *as if* any
module could be extracted into its own service later. That means designing to
interfaces now so a future extraction only swaps the implementation (in-process call →
HTTP/gRPC client) without touching calling code.

### Module Boundary Rules
- Every module (package) exposes a **service interface** — callers depend on the
  interface, never on another module's entities or repositories directly.
- Cross-module data exchange happens only via **DTOs / records** passed through those
  interfaces — never by one module querying another module's JPA entities/tables.
- Wire implementations via Spring Dependency Injection so a future swap to a remote
  client only touches the bean definition, not the caller.

### Service Layer Modules (Internal Bounded Contexts)
- **Product Catalog Module** — read-heavy; exposes product details and availability
  lookups.
- **Cart Module** — manages a customer's current cart/session state.
- **Pricing & Promotion Module** — implements a Strategy-pattern-style
  `calculateTotal(cart, discountStrategy)`; evaluates discounts and taxes locally.
- **Checkout Orchestrator Module** — the coordinator; calls Cart, Pricing, and
  Inventory through their interfaces to assemble the final order payload.
- **Inventory Module** — exposes a strict `reserveInventory(items)` interface; owns all
  warehouse/stock locking logic internally.
- **Payment Module** — integrates with (mock/simulated) external gateways; exposes
  `processPayment()` / `refundPayment()`.
- **Order Management Module (OMS)** — owns the order state machine (`placed ->
  confirmed -> ... -> returned`).
- **Fulfillment Module** — handles the physical logistics slice of the lifecycle
  (`packed -> shipped -> delivered`).

---

## 🏗️ Domain & Business Logic Rules

### 1. Order & Inventory Management
- **Concurrency:** Inventory must be reserved correctly under concurrent purchases so the same unit cannot be oversold across warehouses. Always use JPA pessimistic locking (`@Lock(LockModeType.PESSIMISTIC_WRITE)`) or optimistic locking (`@Version`) for inventory deduction.
  - *Current state:* single shared database, so standard ACID row-level locking or
    `@Version` optimistic concurrency is sufficient — implemented entirely inside the
    Inventory Module behind its `reserveInventory(items)` interface.
  - *Future state:* if the Inventory Module is ever extracted, only its internal
    implementation swaps (e.g., to a distributed lock or a Redis Lua script) — the
    interface contract callers depend on does not change.
- **Lifecycle:** Strictly adhere to the order fulfillment lifecycle: `placed -> confirmed -> packed -> shipped -> delivered -> returned`. Use a State pattern or strict transition validation.
- **Features to Include:** Support discounts, taxes, returns, and refunds explicitly in the data model and services.

### 2. Transactionality & Async Pipelines
- **Atomicity:** Order placement MUST atomically reflect cart, inventory, and payment state. Wrap these operations in a single `@Transactional` method.
  - *Current state:* because Checkout, Inventory, and Order modules share one process
    and one database, the Checkout Orchestrator wraps the cart → order conversion in a
    single local transaction; a payment failure rolls back the inventory reservation
    and order creation automatically.
  - *Future state:* if these modules are later split across services, this local
    transaction is the seam where a Saga pattern (discrete calls + compensating
    events) would replace the single `@Transactional` block.
- **Non-Blocking Downstream:** The downstream pipeline (fulfillment routing, customer notifications, audit logging) MUST run without blocking the customer's checkout response. Use Spring `@Async` and `ApplicationEventPublisher` to decouple these processes.
  - Treat `ApplicationEventPublisher` as a **local, in-memory event bus**: on successful
    checkout commit, the Checkout Orchestrator publishes an `OrderConfirmedEvent` and
    returns the response immediately; `@Async` listeners (Notification Service, Audit
    Service, Fulfillment routing) consume it off the request thread. This keeps the
    seam ready for a future swap to a real broker (Kafka/RabbitMQ) without changing the
    publishing call site.

### 3. Role-Based Access Control (RBAC)
Implement basic authorization for these specific roles:
* **Admin:** Manage catalog, warehouses, inventory, and discounts.
* **Customer:** Browse, manage cart, checkout, return, and track orders.
* **Warehouse Staff:** Update fulfillment status.

---

## ⚡ Data & Caching Strategy
- **Layering:** Strictly separate Controllers, Services, and Repositories. Use Java Records for DTOs.
- **Caching (Caffeine/Redis):**
    - Cache the multi-category product catalog to optimize browsing.
    - Evict catalog caches appropriately on Admin updates.
    - Do NOT cache real-time inventory counts used for checkout validation to avoid stale reads during concurrent purchases.

---

## 🧪 Testing & Validation Standards
- **Input Validation:** Implement strict validation and error handling using `@Valid` and a global `@RestControllerAdvice`.
- **Testing:** Write Unit and Integration Tests covering the core flows (especially checkout, concurrency, and order state transitions). Use **Zonky embedded PostgreSQL** (`io.zonky.test:embedded-database-spring-test`) for real-PostgreSQL integration testing — it runs actual Postgres binaries in-process with no Docker daemon required (the dev machine has no Docker; Testcontainers was deliberately swapped out for this reason).

---

## 🛑 Out of Scope (Do Not Generate)
- No deployment, containerization (Docker), or CI/CD pipelines.
- No production-grade observability, monitoring, or alerting configurations.
- No UI components or frontend integrations.