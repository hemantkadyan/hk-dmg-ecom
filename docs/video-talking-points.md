# Video Talking Points (target: under 10 minutes)

## 1. Approach (~2 min)
- Read the assignment PDF, split guidance into two living docs: `Agents.md` (domain
  rules — modular monolith, module boundaries, locking/atomicity/async requirements,
  what's explicitly out of scope) and `CLAUDE.md` (process — the finalized feature
  checklist and a ~25-commit vertical-slice execution plan).
- Treated the requirement as intentionally open-ended: every scoping call not literally
  dictated by the brief (cancellation boundary, warehouse-split allocation strategy,
  returns approval workflow, order-status aggregation across warehouses, etc.) is
  recorded as a numbered assumption in `README.md`, written in the same session it was
  decided — 36 of them by the end, each with a one-line "why."
- Worked phase-by-phase: foundation → catalog/warehouse → inventory → pricing → cart →
  payment/checkout → orders/fulfillment/cancellation/returns → cross-cutting
  (notifications/audit/caching/OpenAPI/seed data) → docs. Each phase landed as one or
  more commits, each commit carrying its own tests.

## 2. Tech stack reasoning (~2 min)
- **Spring Boot 3.5 / Java 21 / PostgreSQL**: mainstream, well-supported, matches the
  assignment's stated constraints exactly (no microservices, single shared schema).
- **Modular monolith, not layered-by-technical-concern**: packages are bounded contexts
  (catalog, inventory, pricing, cart, checkout, payment, order, fulfillment, returns,
  notification, audit) each exposing a service interface; cross-module calls never touch
  another module's JPA entities directly (plain FK-value fields instead of `@ManyToOne`
  where that would create a cross-module entity coupling — see README assumption 13).
  This is deliberately shaped so any one module could later be extracted into its own
  service without touching callers.
- **Flyway** for versioned schema migrations; **Zonky embedded Postgres** instead of
  Testcontainers for integration tests, since the dev machine has no Docker daemon and
  Zonky runs real Postgres binaries in-process — same engine, same locking semantics,
  zero container runtime dependency.
- **`@Lock(PESSIMISTIC_WRITE)` over `@Version`** for every concurrency-sensitive mutation
  (inventory reserve/release/deduct, payment capture/refund, fulfillment transitions) —
  found and fixed a real bug where mixing the two caused Hibernate to return
  stale cached field values after a genuine DB-level lock was acquired.
- **`ApplicationEventPublisher` as a local event bus** (`OrderPlacedEvent`,
  `OrderStatusChangedEvent`, `RefundProcessedEvent`, `StockAdjustedEvent`) with
  `@Async @TransactionalEventListener(AFTER_COMMIT)` consumers for fulfillment routing,
  notifications, and audit logging — keeps checkout's response fast and the seam ready
  for a future swap to a real broker without touching the publishing call sites.

## 3. AI workflow (~2-3 min)
- Built entirely through Claude Code, driven from the finalized `CLAUDE.md` plan.
- Batched implementation: wrote several commits' worth of code and tests, ran `mvnw
  compile`/`test-compile` between chunks to catch errors early, then ran the full `mvnw
  verify` (tests + 100% JaCoCo gate) once per batch before splitting the verified diff
  into individually-described commits — avoids re-running the (slower) embedded-Postgres
  suite after every single file change.
- Persistent memory across sessions captured standing preferences (this batch-then-split
  workflow, git identity requirements) and project-specific technical findings (the
  Hibernate locking bug, later the shared-cache test-isolation bug) so later sessions
  didn't have to rediscover them.
- See `docs/ai-development-notes.md` for the fuller chronological account of what was
  asked at each stage and the two most interesting bugs the process surfaced.

## 4. Testing approach (~2 min)
- Every commit ships code + tests together; JaCoCo is configured to **fail the build**
  below 100% line/branch/method coverage (excluding only the Boot entrypoint and
  Lombok-generated code) — a hard gate, not a target.
- Three layers: Mockito unit tests per service (every legal/illegal branch), full
  `@SpringBootTest` + MockMvc + Zonky integration tests per controller (RBAC matrices,
  end-to-end flows), and dedicated multi-threaded concurrency tests
  (`ExecutorService` + paired `CountDownLatch`s) proving no-oversell on inventory,
  no-double-redemption on coupons, and safe idempotency-key races on checkout — under
  genuine concurrent load, not mocked timing.
- Closing demo: walk through Swagger UI against the seed profile — register/login,
  browse catalog, add to cart, apply the `WELCOME10` coupon, checkout, watch fulfillment
  auto-route and confirm the order, staff pack/ship/deliver, customer views
  notifications, admin views the audit log, then a partial return end-to-end.
