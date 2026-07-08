# Claude Instructions: E-Commerce Order Management Assignment

This file governs how Claude should **operate on this assignment** — scope ownership,
submission requirements, and the step-by-step execution plan. For the **domain rules,
tech stack, and business logic** of the system itself, see [Agents.md](Agents.md) — do
not duplicate that content here; if a technical question arises, defer to Agents.md as
the single source of truth.

---


## 🧭 Framing — Own the Scoping Decisions

The product requirement is **intentionally open-ended**. Claude (and the user) own:
- Which entities to model.
- Which APIs to expose.
- Which edge cases to handle.
- What to explicitly leave out.

Interpret the requirement generously. A feature-rich solution is rewarded on both
**breadth** (more of the domain covered) and **depth** (edge cases, correctness under
concurrency, clean layering) — this is itself part of what's being evaluated.

**Every meaningful assumption must be documented in `README.md`** as it's made, not
retrofitted at the end. When Claude makes a scoping call not explicitly dictated by
Agents.md (e.g., "orders can only be cancelled before `packed`"), write it into the
README's Assumptions section in the same work session.

---

## ✅ Finalized Feature Scope

Confirmed with the user. `[R]` = explicitly required by the PDF; `[A]` = logical
assumption/enrichment adopted to maximize breadth+depth, documented in README when
built. Check items off (`- [x]`) as each lands during the phases below — this list is
the living scope contract and implementation tracker for the assignment.

**Resolved decision points:**
- **Auth mechanism:** JWT-based stateless auth with roles embedded in the token.
- **Cancellation boundary:** customer may cancel only while order is before `packed`.
- **Warehouse allocation:** a single order MAY split across multiple warehouses
  (greedy allocation from warehouse with most available stock).
- **Returns:** 30-day post-delivery window, requires an approval step, partial
  (per-item/qty) returns allowed.

### Product Catalog Module
- [x] `[R]` Multi-category product catalog with browse endpoints
- [x] `[A]` Category hierarchy (parent → child)
- [x] `[A]` Admin CRUD for products and categories
- [x] `[A]` Search/filter (name, category incl. subcategories, price range) + sort + pagination
- [x] `[A]` Product soft-delete / active flag (historical orders keep references)
- [x] `[A]` SKU per product; availability derived live from cross-warehouse inventory

### Cart Module
- [x] `[R]` Customer cart (add / update qty / remove / view)
- [x] `[A]` One active cart per customer; idempotent add (existing line increments qty)
- [x] `[A]` Cart view returns computed price preview (subtotal, discounts, tax, total)
- [x] `[A]` Cart validation flags out-of-stock/price-changed lines at view/checkout
- [x] `[A]` Clear-cart endpoint; per-line max-quantity limit

### Pricing & Promotion Module
- [x] `[R]` Discounts and taxes supported in model + services
- [x] `[A]` Percentage and flat-amount discount types
- [x] `[A]` Automatic (product/category-level) and coupon-code (cart-level) discount scopes
- [x] `[A]` Coupon rules: validity window, min order value, global + per-customer usage limits
- [x] `[A]` Stacking policy: one coupon per order; automatic discounts best-of per item, no stacking
- [x] `[A]` Tax classes per category; tax computed on discounted subtotal
- [x] `[A]` Admin CRUD for discounts, coupons, tax rates
- [x] `[A]` Immutable pricing snapshot stored per order line

### Checkout Orchestrator Module
- [x] `[R]` Checkout atomically reflects cart + inventory + payment in one transaction
- [x] `[A]` Shipping address captured and snapshotted onto the order
- [x] `[A]` Idempotency-Key header on checkout to prevent duplicate orders on retry
- [x] `[A]` Failure semantics: 409 w/ per-item detail on insufficient stock; full rollback on payment decline
- [x] `[A]` Cart cleared only on successful order placement

### Inventory Module
- [x] `[R]` Stock tracked per (product, warehouse); concurrency-safe, no oversell
- [x] `[A]` `onHand` / `reserved` / `available` model; reserve at placement, deduct at ship, release on cancel/payment failure
- [x] `[A]` Multi-warehouse greedy allocation (order may split across warehouses)
- [x] `[A]` Warehouse CRUD (admin); stock adjustments (admin + warehouse staff) with reason codes
- [x] `[A]` Inventory ledger: append-only movement history
- [x] `[A]` Low-stock report endpoint (per-item threshold)

### Payment Module
- [x] `[R]` Payment processing at checkout; refunds supported
- [x] `[A]` Simulated gateway with deterministic decline trigger (e.g. magic card number)
- [x] `[A]` Payment lifecycle: `pending → captured/failed → refunded/partially_refunded`
- [x] `[A]` Full refund on pre-shipment cancellation; partial per-item refunds on returns

### Order Management Module (OMS)
- [x] `[R]` Strict lifecycle `placed → confirmed → packed → shipped → delivered → returned` with legal-transition enforcement
- [x] `[R]` Customer can track own orders
- [x] `[A]` Order status history table (transition, actor, timestamp)
- [x] `[A]` Customer: paginated order list + filter by status; order detail w/ price breakdown
- [x] `[A]` Admin: list/search all orders
- [x] `[A]` Cancellation up to `packed`; releases reservation + auto-refunds if captured
- [x] `[A]` Returns sub-lifecycle `requested → approved/rejected → received → refunded`; 30-day window; partial returns; restock on receipt

### Fulfillment Module
- [x] `[R]` Warehouse staff update fulfillment status; routing runs async post-checkout
- [x] `[A]` Routing assigns lines per inventory allocation; per-warehouse staff queue
- [x] `[A]` Warehouse staff scoped to their own warehouse's assignments
- [x] `[A]` Shipment record with mock tracking number at `shipped`

### Cross-Cutting
- [x] `[R]` RBAC for admin/customer/warehouse staff
- [x] `[R]` Input validation + consistent global error responses
- [x] `[R]` Unit + integration tests (embedded PostgreSQL) for core flows
- [x] `[R]` Async pipeline: fulfillment routing, notifications, audit logging off checkout thread
- [x] `[A]` In-app notification records (no real email) with a "my notifications" endpoint
- [x] `[A]` Async audit log: actor, action, entity, payload for significant writes
- [x] `[A]` Self-registration endpoint; seed data (admin, staff, customers, catalog, stock)
- [x] `[A]` OpenAPI/Swagger UI
- [x] `[A]` `/api/v1` prefix; single currency (INR); `BigDecimal` money everywhere
- [x] `[A]` Caffeine caching for catalog reads (category/product), evicted on admin
      catalog mutations; inventory availability never cached

### Explicitly Left Out (documented in README)
Wishlist, product reviews, guest checkout, backorders/waitlists, multi-currency, real
payment/email/shipping integrations, invoice PDF generation, inter-warehouse stock
transfer, rate limiting, webhooks.

---

## 🗺️ Global Execution Plan

Work through these phases in order. Commit at the end of each phase with a message
describing what was completed. Re-read Agents.md before starting any phase that touches
domain logic — it is authoritative for *what* to build; this plan is authoritative for
*in what order* and *how to verify*.

### Phase 0 — Repo & Project Scaffold
- Confirm/initialize the Spring Boot project (Maven or Gradle), Java 21 toolchain.
- Set up package structure: `controller`, `service`, `repository`, `entity`, `dto`,
  `config`, `exception`, `security`.
- Configure `application.yml` for PostgreSQL, add Zonky embedded-Postgres + JUnit5 test deps.
- Commit: "project scaffold".

### Phase 1 — Domain Modeling
- Model entities: Product, Category, Warehouse, InventoryItem, Customer/User, Role,
  Cart, CartItem, Order, OrderItem, OrderStatusHistory, Payment, Discount, Tax, Return,
  Refund, AuditLog (adjust as scoping decisions dictate — document in README).
- Encode the order lifecycle (`placed -> confirmed -> packed -> shipped -> delivered ->
  returned`) as an enum with explicit legal-transition rules.
- Commit: "domain model".

### Phase 2 — Persistence Layer
- Write Spring Data JPA repositories per entity.
- Add `@Version` columns / pessimistic lock queries where Agents.md requires them for
  inventory.
- Add schema migrations (Flyway/Liquibase) if used.
- Commit: "persistence layer".

### Phase 3 — Core Services & Business Logic
- Catalog service (browse/filter by category).
- Cart service.
- Checkout/order service with the atomic cart+inventory+payment transaction.
- Inventory reservation service with the concurrency-safe locking strategy.
- Discount/tax calculation, returns/refunds services.
- Commit per service as it's completed, not all at once.

### Phase 4 — Async & Eventing Pipeline
- Wire `ApplicationEventPublisher` + `@Async` listeners for fulfillment routing,
  customer notifications, and audit logging so checkout response isn't blocked.
- Configure a dedicated async executor (don't use the default `SimpleAsyncTaskExecutor`
  in a way that's unbounded).
- Commit: "async pipeline".

### Phase 5 — REST API Layer
- Controllers per resource; request/response DTOs as Java records.
- Pagination/filtering on catalog and order listing endpoints.
- Commit: "REST APIs".

### Phase 6 — RBAC / Security
- Implement basic role-based auth for admin / customer / warehouse staff.
- Method- or endpoint-level authorization checks matching each role's allowed actions.
- Commit: "RBAC".

### Phase 7 — Caching
- Configure the cache provider; cache catalog reads, evict on admin catalog/discount
  updates, and confirm real-time inventory checks never hit the cache.
- Commit: "caching".

### Phase 8 — Validation & Error Handling
- `@Valid` on all inbound DTOs.
- Global `@RestControllerAdvice` with a consistent error response shape.
- Commit: "validation & error handling".

### Phase 9 — Testing
- Unit tests per service (mocked repositories).
- Embedded-Postgres-backed integration tests for: checkout happy path, concurrent
  purchase/oversell prevention, full order lifecycle transitions, RBAC enforcement,
  returns/refunds.
- Commit: "tests".

### Phase 10 — Documentation & Submission Prep
- Finalize `README.md`: setup/run steps, architecture overview, full assumptions list,
  API summary, test-running instructions, skills-used list.
- Verify Agents.md and CLAUDE.md are current and checked in.
- Verify raw development artifacts (prompts, PDF, notes) are present in the repo.
- Review commit history for a legible, multi-commit progression (squash nothing).
- Draft talking points for the video: approach, tech stack reasoning, AI workflow,
  testing approach — keep under 10 minutes.

---

## 🔁 Working Agreement

- Agents.md = domain/technical source of truth. CLAUDE.md = process, scope-ownership,
  and submission source of truth. Don't let the two drift into duplicating each other —
  if a new domain rule is decided, add it to Agents.md; if a new process step is decided,
  add it here.
- Prefer small, phase-scoped commits over large batched ones — the assignment explicitly
  expects "multiple commits during the development phase."
- Document assumptions in the README as they're made, not after the fact.
