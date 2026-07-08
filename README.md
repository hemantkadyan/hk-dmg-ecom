# hk-dmg-ecom

E-Commerce Order Management System — DMG take-home assignment submission.

A feature-rich **modular monolith** backend API built with Spring Boot 3.5.x / Java 21 /
PostgreSQL. See [Agents.md](Agents.md) for the architecture & domain rules and
[CLAUDE.md](CLAUDE.md) for the finalized feature scope and execution plan used to drive
development.

## Setup & Run

**Prerequisites**: Java 21, a running PostgreSQL 14+ instance. No Docker required —
integration tests use Zonky's embedded Postgres, and the app itself just needs a real
Postgres to point at.

```bash
createdb hkecom                 # database name/user/pass default to hkecom/hkecom/hkecom
./mvnw spring-boot:run
```

The app runs on `http://localhost:8080`. Flyway migrations apply automatically on
startup. An admin account is always bootstrapped on first run (`AdminAccountInitializer`)
from the `app.admin.*` properties below.

**Configuration** (all overridable via environment variable, see `application.yml`):

| Variable                     | Default                                             | Purpose                          |
|-------------------------------|------------------------------------------------------|-----------------------------------|
| `JWT_SECRET`                  | dev-only placeholder                                  | HS256 signing key                |
| `JWT_EXPIRATION_MINUTES`      | `60`                                                   | Token lifetime                   |
| `ADMIN_EMAIL` / `ADMIN_PASSWORD` / `ADMIN_FULL_NAME` | `admin@hkecom.local` / `ChangeMe123!` / `System Administrator` | Bootstrap admin account |
| `TAX_DEFAULT_RATE`            | `0.18`                                                 | Fallback tax rate (fraction, not %) |
| `CART_MAX_QUANTITY_PER_LINE`  | `10`                                                    | Per-line cart quantity cap       |

**Demo data**: run with the `seed` Spring profile active to get 2 warehouses, 2
warehouse-staff accounts, 2 customers, a 4-category tree, 3 products with stock, one
discount, and one coupon (`WELCOME10`) — see assumption 35. All seeded accounts use
password `Password123!`.

```bash
SPRING_PROFILES_ACTIVE=seed ./mvnw spring-boot:run
```

**API docs**: Swagger UI is at `http://localhost:8080/swagger-ui/index.html` (public,
no auth needed to view); use the "Authorize" button with a JWT from `/api/v1/auth/login`
to try authenticated endpoints directly from the UI.

## Architecture Overview

Single Spring Boot process, internally partitioned into one-way-dependent modules (Java
packages) — no module reaches into another's JPA entities or repositories, only its
public service interface + DTOs (see Agents.md's Module Boundary Rules, and README
assumption 13 for the specific InventoryItem/Discount/CategoryTaxAssignment decoupling
pattern). Every layer follows Controller → Service (interface + impl) → Repository →
Entity, with request/response DTOs as Java records.

```
                        ┌───────────┐      ┌────────────┐
                        │   auth    │      │  security  │  (JWT issuance/validation, RBAC)
                        └─────┬─────┘      └────────────┘
                              │
   ┌──────────┐        ┌──────▼─────┐        ┌───────────┐        ┌───────────┐
   │ catalog  │◄───────┤    cart    │───────►│  pricing  │        │ warehouse │
   │(category,│        └──────┬─────┘        │(tax/disc- │        └─────┬─────┘
   │ product) │               │               │ ount/     │              │
   └────┬─────┘               │               │ coupon)   │        ┌─────▼─────┐
        │                     ▼               └─────┬─────┘        │ inventory │
        │              ┌─────────────┐               │              │(stock,    │
        └─────────────►│  checkout   │◄──────────────┘              │ ledger,   │
                       │(orchestrator,│                              │ reserve)  │
                       │ cancellation)│◄─────────────────────────────┴─────┬─────┘
                       └──────┬──────┘                                    │
                              │              ┌───────────┐                │
                              ├─────────────► │  payment  │                │
                              │               └───────────┘                │
                              ▼                                            │
                       ┌─────────────┐        ┌──────────────┐             │
                       │    order    │◄───────┤ fulfillment  │◄────────────┘
                       │ (lifecycle, │        │(routing, pack/│
                       │  history)   │        │ ship/deliver) │
                       └──────┬──────┘        └──────────────┘
                              │
                       ┌──────▼──────┐
                       │   returns   │
                       └─────────────┘

     common.event (ApplicationEventPublisher, in-process event bus)
              │  OrderPlacedEvent / OrderStatusChangedEvent /
              │  RefundProcessedEvent / StockAdjustedEvent
              ▼
     ┌────────────────┐        ┌──────────┐
     │  notification  │        │  audit   │   ← both @Async @TransactionalEventListener
     └────────────────┘        └──────────┘     consumers, off the request thread
```

Cross-cutting: `common.error` (global exception handler + error contract),
`common.cache` (Caffeine catalog caching), `common.async` (bounded executor for
`@Async`), `common.config` (OpenAPI), `seed` (demo data, profile-guarded).

Concurrency-sensitive mutations (inventory reserve/release/deduct, payment capture/
refund, fulfillment assignment transitions) use `@Lock(PESSIMISTIC_WRITE)` row locks
rather than optimistic `@Version` columns — see README assumption 13's cross-reference
and the dedicated `fix(inventory)` commit for why the two don't mix safely with
Hibernate's persistence-context caching.

## System Walkthrough

A visual, more narrative version of this section — with the same content as an
interactive page — is also published as a Claude Artifact and as
[`docs/hkecom-explainer-report.pdf`](docs/hkecom-explainer-report.pdf).

For a request-by-request demo of the happy path, see the hosted, playable version —
[claude.ai/code/artifact/1fec94d3-49b9-4ac7-8755-eac6a8c0d290](https://claude.ai/code/artifact/1fec94d3-49b9-4ac7-8755-eac6a8c0d290) —
or the same file checked in at
[`docs/order-lifecycle-terminal-demo.html`](docs/order-lifecycle-terminal-demo.html). It's
an animated terminal replay of a real `curl` session (login → cart → checkout → async
fulfillment routing → pack/ship/deliver → notifications → audit log), captured verbatim
against a locally running, seeded instance.

### Three roles, one order

Every order threads through three perspectives:

**Customer**
1. **Register & browse** — `POST /auth/register` self-serves a CUSTOMER account; catalog
   browsing is public and cached, but live inventory is never part of that cache.
2. **Build a cart** — adding a line is idempotent (repeats increment quantity); `GET
   /cart` returns a full priced breakdown plus flags if stock or price changed since
   the item was added.
3. **Checkout, atomically** — `POST /checkout` with an `Idempotency-Key` header reserves
   stock, captures payment, snapshots prices, redeems any coupon, and clears the cart in
   one transaction; a decline or a stock shortfall rolls back all of it.
4. **Track the order** — `GET /orders/{id}/history` shows the full transition trail;
   fulfillment auto-confirms it within moments of checkout, off the request thread.
5. **Cancel, or return** — cancel while `placed`/`confirmed` (auto-refunds); once
   `delivered`, request a partial return within a 30-day window, pending admin approval.
6. **Stay in the loop** — placement, every status change, and any refund each generate
   an async notification (`GET /notifications`).

**Warehouse Staff**
1. **Own-warehouse queue** — admin-created, bound to one warehouse; every fulfillment
   endpoint is scoped to that binding (`GET /fulfillment/warehouses/{ownId}/queue`).
2. **Assignments appear automatically** — a confirmed order splits into one
   `FulfillmentAssignment` per warehouse its stock was reserved from, created by an
   async listener the instant checkout commits.
3. **Pack → ship → deliver** — three sequential POSTs per assignment; shipping converts
   a reservation into a real stock deduction and issues a mock tracking number.
4. **The order waits for every warehouse** — on a split order, the customer-visible
   status only advances once *every* assigned warehouse agrees.
5. **Keep stock honest** — reason-coded adjustments append to a permanent ledger and
   feed the audit trail.

**Admin**
1. **Shape the catalog** — categories, products/SKUs, tax classes, automatic discounts,
   coupon codes — all cache-evicting on write, so a customer never sees a stale price.
2. **Stand up warehouses** — create warehouses and staff; deactivation is blocked while
   the warehouse still holds live stock.
3. **Approve returns** — approve/reject a request, then mark it received (restock) and
   refunded (proportional, discount-aware) as independent steps.
4. **Watch the audit trail** — `GET /audit-log?entityType=&actorEmail=` surfaces every
   order placement, status change, refund, and stock adjustment.

### Order lifecycle: a strict state machine, not a status field

Every transition is validated against an explicit legal-transition map
(`OrderStatus.canTransitionTo`) and recorded in an append-only history table (actor,
previous status, new status, timestamp):

```
PLACED ──▶ CONFIRMED ──▶ PACKED ──▶ SHIPPED ──▶ DELIVERED
  │             │                                   │
  └────────▶ CANCELLED                              └──▶ RETURNED
```

- **Happy path** is auto-confirmed by fulfillment routing, and only advances past
  `PACKED`/`SHIPPED`/`DELIVERED` once *every* warehouse assignment for the order agrees
  (assumption 20).
- **CANCELLED** is customer- or admin-initiated, only legal before `packed` — releases
  the reservation and auto-refunds (assumption 2).
- **RETURNED** is only reached once every line across every return request on the order
  has been refunded (assumption 30).

### Async pipeline: checkout publishes, nothing downstream blocks it

Placing an order, changing its status, processing a refund, or adjusting stock each
publish a plain event through Spring's in-process `ApplicationEventPublisher`. Three
independent listeners consume the same events — fulfillment routing, notifications, and
audit logging — each `@Async` and gated to fire only `AFTER_COMMIT`, so a listener
failure can never roll back the triggering transaction and the caller's response never
waits on them:

```
checkout / order / payment / inventory
        │
        ├─ OrderPlacedEvent ─────────┐
        ├─ OrderStatusChangedEvent ──┼──▶  Fulfillment routing
        ├─ RefundProcessedEvent ─────┼──▶  Notifications
        └─ StockAdjustedEvent ───────┴──▶  Audit trail
```

### Notable technical decisions

- **Locking over versioning** — every concurrency-sensitive mutation takes a
  `PESSIMISTIC_WRITE` row lock rather than an optimistic `@Version`; a concurrent-
  checkout test against 2 units of stock with 5 competing requests proves exactly 2
  succeed, every time.
- **The staleness bug that testing caught** — mixing `@Version` with a pessimistic lock
  let Hibernate return a stale entity even after the real DB lock was granted; fixed by
  dropping the version column and force-refreshing on locked reads (see the dedicated
  `fix(inventory)` commit).
- **Fulfillment locks the whole order** — packing one warehouse's assignment locks
  *every* assignment on that order, not just the one being touched, closing a race where
  two staff transitioning different warehouses could each miss the other's completion
  (assumption 23).
- **Caching, deliberately scoped** — only Category and Product reads are cached, never
  inventory availability; adding the cache surfaced its own shared-test-context bug,
  fixed with an explicit cache-clear between test methods (assumption 34).

## API Summary

All endpoints are under `/api/v1`. Full request/response schemas are in Swagger UI.

| Module | Endpoint | Roles | Notes |
|---|---|---|---|
| Auth | `POST /auth/register`, `POST /auth/login` | public | JWT issuance |
| Users | `GET /users/me`, `GET /users` | self / ADMIN | |
| Categories | `GET /categories`, `GET /categories/tree`, `GET /categories/{id}` | public | browse |
| Categories | `POST/PUT/DELETE /categories[/{id}]` | ADMIN | |
| Products | `GET /products`, `GET /products/{id}`, `GET /products/{id}/availability` | public | search/filter/paginate; availability is live, never cached |
| Products | `POST/PUT/DELETE /products[/{id}]`, `POST /products/{id}/activate` | ADMIN | |
| Warehouses | `GET /warehouses`, `GET /warehouses/{id}` | ADMIN | |
| Warehouses | `POST/PUT/DELETE /warehouses[/{id}]`, `POST /warehouses/{id}/activate`, `POST /warehouses/{id}/staff` | ADMIN | staff creation bound to warehouse |
| Inventory | `POST /inventory/warehouses/{id}/products/{id}/adjust` | ADMIN / own-warehouse STAFF | reason-coded adjustment |
| Inventory | `GET /inventory/warehouses/{id}/low-stock` | ADMIN / own-warehouse STAFF | |
| Inventory | `GET /inventory/items/{id}/ledger` | ADMIN | append-only movement history |
| Discounts | `GET/POST/PUT/DELETE /discounts[/{id}]` | ADMIN | |
| Tax classes | `GET/POST/PUT/DELETE /tax-classes[/{id}]`, `PUT/DELETE /tax-classes/categories/{id}/assignment` | ADMIN | |
| Coupons | `GET/POST/PUT/DELETE /coupons[/{id}]` | ADMIN | |
| Cart | `GET /cart`, `POST /cart/items`, `PUT /cart/items/{productId}`, `DELETE /cart/items/{productId}`, `DELETE /cart` | CUSTOMER | own cart only; view returns full price breakdown + flags |
| Checkout | `POST /checkout` | CUSTOMER | `Idempotency-Key` header required; atomic reserve+order+payment |
| Orders | `GET /orders`, `GET /orders/{id}`, `GET /orders/{id}/history` | own / ADMIN | `GET /orders/admin` for all-orders |
| Orders | `POST /orders/{id}/cancel` | own / ADMIN | only while `placed`/`confirmed` |
| Returns | `POST/GET /orders/{orderId}/returns`, `GET /returns/{id}`, `GET /returns` | own / ADMIN | `GET /returns/admin` for all |
| Returns | `POST /returns/{id}/approve\|reject\|receive\|refund` | ADMIN | |
| Fulfillment | `GET /fulfillment/warehouses/{id}/queue` | ADMIN / own-warehouse STAFF | |
| Fulfillment | `POST /fulfillment/warehouses/{id}/assignments/{id}/pack\|ship\|deliver` | ADMIN / own-warehouse STAFF | ship deducts stock + creates a shipment |
| Notifications | `GET /notifications`, `POST /notifications/{id}/read` | CUSTOMER | own notifications only |
| Audit log | `GET /audit-log?entityType=&actorEmail=` | ADMIN | |

## Assumptions

Documented as they are made, per the working agreement in CLAUDE.md.

1. **Auth**: JWT-based stateless auth (HS256, roles claim). "Basic RBAC" per the
   assignment; OAuth/SSO/MFA explicitly out of scope.
2. **Cancellation**: a customer may cancel an order only before it reaches `packed`
   (i.e., in `placed` or `confirmed`). Cancellation releases inventory reservations and
   auto-refunds captured payments.
3. **Warehouse allocation**: a single order may be fulfilled from multiple warehouses;
   allocation is greedy from the warehouse with the most available stock.
4. **Returns**: allowed within 30 days of delivery, require admin approval, and may be
   partial (per item/quantity). Received returns restock inventory; refunds are
   proportional and discount-aware.
5. **Currency**: single currency (INR); all monetary values use `BigDecimal`
   (scale 2, `HALF_UP`).
6. **Integration testing**: real-PostgreSQL integration tests run on **Zonky embedded
   Postgres** instead of Testcontainers — the development machine has no Docker daemon,
   and embedded Postgres exercises the same engine (locking semantics included) with no
   container runtime dependency.
7. **Order status aggregation**: for multi-warehouse orders, the order advances to
   `packed`/`shipped`/`delivered` only when *all* its warehouse fulfillment assignments
   reach that state.
8. **Payments**: processed by a simulated in-process gateway (no real PSP integration);
   a designated test card number deterministically declines to make failure paths
   demonstrable and testable.
9. **Product visibility**: deactivating a product (soft delete) removes it from
   search/browse results, but its detail-by-id endpoint still resolves — a direct
   link or historical order reference to a deactivated product doesn't 404. Only the
   catalog *discovery* surface (search/list) enforces the active filter.
10. **Category/product sibling & SKU uniqueness**: case-insensitive, enforced by
    partial/expression unique indexes rather than a plain column constraint (a plain
    `UNIQUE(parent_id, name)` wouldn't actually constrain root-level categories, since
    SQL treats every `NULL` as distinct).
11. **Warehouse deactivation**: blocked (409) when the warehouse has on-hand stock,
    mirroring the category/product-with-children pattern.
12. **Staff accounts**: created only by an admin via `POST /api/v1/warehouses/{id}/staff`
    (bound to that warehouse at creation); there is no self-registration path for
    `WAREHOUSE_STAFF`, matching the assignment's role model (only customers self-serve).
13. **Inventory/Pricing decoupling from Catalog**: InventoryItem, Discount, and
    CategoryTaxAssignment reference `productId`/`categoryId`/`warehouseId` as plain
    foreign-key values rather than JPA `@ManyToOne` relationships (DB-level FK
    constraints still enforce integrity). This keeps those modules one-way dependent on
    Catalog/Warehouse's *service interfaces* (for existence validation) without Catalog
    ever depending back on them — avoiding a circular Spring bean dependency between,
    e.g., `ProductServiceImpl` and `InventoryServiceImpl`. `GET
    /api/v1/products/{id}/availability` is therefore a controller-level composition
    (ProductController calls InventoryService directly) rather than a field baked into
    `ProductResponse`.
14. **Tax rate representation**: stored and configured as a fraction (`0.18` = 18%), not
    a whole-number percentage; `app.tax.default-rate` (default `0.18`) is used whenever
    a category has no explicit tax-class assignment.
15. **Discount value caps**: `PERCENTAGE` discounts/coupons are capped at `1.0` (100%);
    `FLAT` discounts/coupons are clamped at the price/subtotal they're applied to, so a
    line or order total can never go negative.
16. **Coupon vs. tax ordering**: automatic (product/category) discounts reduce each
    line's taxable base — tax is computed on the post-automatic-discount subtotal. The
    cart-level coupon is applied *after* tax, as a final deduction on the grand total
    (a coupon is "money off your bill," not a further reduction of the taxable amount) —
    it does not affect `totalTax`.
17. **Inventory ledger visibility**: viewing an item's ledger history
    (`GET /api/v1/inventory/items/{id}/ledger`) is admin-only; warehouse staff can adjust
    stock and view the low-stock report for their own warehouse, but not the full
    movement history.
18. **Checkout is fully atomic, including coupon redemption**: reserve → create order →
    capture payment → redeem coupon → clear cart all happen in one `@Transactional`
    method. If a coupon's usage limit is exhausted by a concurrent order between the
    cart's pricing preview and this checkout's actual redemption, the *entire* checkout
    rolls back (order, reservation, payment record) rather than silently completing
    without the coupon — the priced breakdown the customer saw included the discount, so
    completing without it would silently overcharge them. Same all-or-nothing rule
    applies to a declined payment: nothing (order, reservation) survives the rollback,
    so a declined attempt leaves no trace to retry against.
19. **Order lifecycle state machine**: `OrderStatus` legal transitions are
    `PLACED→{CONFIRMED,CANCELLED}`, `CONFIRMED→{PACKED,CANCELLED}`, `PACKED→SHIPPED`,
    `SHIPPED→DELIVERED`, `DELIVERED→RETURNED`; `CANCELLED`/`RETURNED` are terminal. Every
    transition is recorded in an append-only `order_status_history` table (previous
    status, new status, actor email, timestamp) so a customer or admin can see the full
    trail, not just the current state.
20. **Order status aggregates only when *all* fulfillment assignments reach that
    status**: an order can split across warehouses (see assumption on multi-warehouse
    allocation), so each warehouse gets its own `FulfillmentAssignment`
    (`PENDING→PACKED→SHIPPED→DELIVERED`). The order only advances to `PACKED` once every
    assignment for that order is `PACKED` (or further along), and likewise for `SHIPPED`/
    `DELIVERED` — a single lagging warehouse holds back the whole order's visible status,
    which reflects the real-world constraint that an order isn't "packed" until every box
    is packed.
21. **`OrderPlacedEvent` triggers fulfillment routing and auto-confirmation**: an
    `@Async @TransactionalEventListener(AFTER_COMMIT)` listener creates one
    `FulfillmentAssignment` per warehouse touched by the order's inventory allocation,
    then transitions the order `PLACED→CONFIRMED` with actor `"SYSTEM"` — this runs after
    the checkout transaction commits, off the request thread, per the assignment's async
    pipeline requirement.
22. **Fulfillment assignment/warehouse mismatch is a 404, not a 403**: the
    `@warehouseAccessGuard.isOwnWarehouse` check on `/fulfillment/warehouses/{warehouseId}/...`
    stops staff from acting outside their own warehouse, but if an admin (or the guard)
    passes a `warehouseId` that doesn't actually own the given `assignmentId`, the service
    treats that combination as not found rather than distinguishing "wrong warehouse"
    from "unknown assignment" — simpler failure semantics, and the two cases are
    indistinguishable from the caller's point of view anyway.
23. **Transitioning one fulfillment assignment locks every assignment on that order**:
    `pack`/`ship`/`deliver` take a `PESSIMISTIC_WRITE` lock across *all* of an order's
    fulfillment assignments (not just the one being transitioned) before checking whether
    "all assignments reached this status." Locking only the target row would let two
    staff members transitioning different warehouse assignments of the same order race:
    each could read the sibling set before the other's write commits and conclude
    aggregation isn't complete, permanently missing the order-level transition. Locking
    the whole sibling set serializes concurrent transitions on the same order, closing
    that race — the same class of concurrency bug documented for inventory reservations,
    applied here to fulfillment aggregation.
24. **Cancellation orchestrator lives in the `checkout` package, not `order`**: cancelling
    an order touches Order (transition to `CANCELLED`), Inventory (release), Fulfillment
    (cancel assignments), and Payment (refund) — the same fan-out shape as placing one.
    Since Fulfillment already depends on Order (via `OrderService`), putting the
    orchestrator inside the `order` package would create an `order` → `fulfillment` →
    `order` package cycle. `checkout` already depends on Order/Inventory/Payment one-way
    for placement, so it's the natural home for the equivalent "unplacement" transaction
    too — `OrderController` just calls across to `checkout.OrderCancellationService`.
25. **A cancelled order's fulfillment assignments that already shipped are left alone,
    not cancelled**: cancellation only reaches `PLACED`/`CONFIRMED` orders (enforced by
    `OrderStatus.canTransitionTo`), but a multi-warehouse order can have one warehouse's
    assignment already `SHIPPED` while the *order's own* aggregate status is still
    `CONFIRMED` (aggregation only advances once *every* assignment reaches a stage — see
    assumption 20). For that shipped warehouse, stock was already deducted (not merely
    reserved), so there's nothing to `release`, and the assignment itself is left
    `SHIPPED` rather than force-`CANCELLED`. The customer would need a post-delivery
    return for just that warehouse's items rather than a cancellation — a narrow edge
    case, explicitly scoped out here rather than folded into cancellation's refund math.
26. **`FulfillmentStatus` aggregation ignores `CANCELLED` siblings**: once any one
    assignment on an order is `CANCELLED`, the pack/ship/deliver aggregation check no
    longer tries to auto-advance that order's status — the order itself is already
    terminal (`CANCELLED`) by the time any assignment reaches that state, so attempting
    a further transition would just throw. This also sidesteps `CANCELLED` accidentally
    satisfying the ordinal-based "has everyone reached at least X" comparison used for
    the PACKED/SHIPPED/DELIVERED aggregation.
27. **Returns are received/restocked as a single admin action, not a per-warehouse staff
    queue like Fulfillment**: unlike shipping (where each warehouse's staff work their own
    queue), a return's `receive` step restocks every returned line in one call. For each
    returned product, the restock destination is the single warehouse holding the
    *largest* original allocation for that product on the order (from
    `OrderService.getWarehouseAllocations`) — not a precise reconstruction of a
    multi-warehouse split shipment. This is a deliberate simplification: correctly
    tracking partial restock-consumption *per warehouse* across multiple, independent
    return requests on the same order would require persisting a warehouse split on each
    `ReturnItem` and reconciling it against prior returns — real complexity for a rare
    edge case (multi-warehouse *and* multiple partial returns for the same product). Total
    on-hand stock is always correct; only the specific warehouse credited can be
    approximate when a product's original shipment was split.
28. **Proportional return refund is derived from each order line's own `lineTotal`, not
    reproportioned against the order's coupon discount**: refund amount for a returned
    quantity is `(lineTotal / orderedQuantity) * returnedQuantity`, where `lineTotal`
    already reflects that line's automatic discount and tax (see the pricing engine).
    A cart-level coupon discount is applied once, at the order-total level, and is not
    clawed back or re-prorated per return line — a common, simple real-world policy (the
    coupon savings aren't reduced by a partial return) and one that avoids needing to
    reproportion a whole-order discount across arbitrary partial-return combinations.
29. **A return's claimed quantity is reserved as soon as it's requested, not just once
    approved**: `request()` validates `quantity ≤ ordered − alreadyClaimed`, where
    `alreadyClaimed` sums quantities across every non-`REJECTED` return request for that
    order/product (`REQUESTED`, `APPROVED`, `RECEIVED`, or `REFUNDED`). This stops two
    pending return requests from jointly over-claiming the same purchased units while
    either is still awaiting a decision; only a `REJECTED` return frees its claimed
    quantity back up. This check is not concurrency-hardened with a pessimistic lock the
    way checkout's inventory reservation is — two *simultaneous* return requests for the
    same order/product could both pass validation in a narrow race. Returns are a
    low-frequency, human-paced workflow (unlike checkout's contended hot path), so this
    risk is accepted and documented rather than adding another locking layer.
30. **An order transitions to `RETURNED` only once every line is refunded, checked fresh
    after each individual return's `refund()` call**: since returns can be requested and
    processed independently and partially, "fully returned" is computed by summing
    `REFUNDED`-status return quantities per product across *all* of the order's return
    requests, every time any one of them completes a refund. A `RECEIVED`-but-not-yet-
    `REFUNDED` return does not count toward this — restocking and financial refund are
    deliberately separate steps (matching the plan's explicit 4-stage lifecycle), so an
    order isn't considered fully returned until the money actually moves.
31. **Notifications and audit logging are separate consumers of the same event bus**:
    rather than adding bespoke events for each cross-cutting concern, `OrderPlacedEvent`,
    `OrderStatusChangedEvent`, `RefundProcessedEvent`, and `StockAdjustedEvent` (published
    from `OrderServiceImpl.transition()`, `OrderCancellationServiceImpl`/`ReturnServiceImpl`
    on refund, and `InventoryServiceImpl.adjustStock()` respectively) are each consumed
    independently by `notification.NotificationEventListener` and
    `audit.AuditEventListener` — both `@Async @TransactionalEventListener(AFTER_COMMIT)`,
    same pattern as fulfillment routing. `OrderPlacedEvent` was extended with
    `customerEmail` (threaded through from checkout) so both consumers can attribute an
    actor without a second lookup.
32. **Audit payload is a JSON string in a `TEXT` column, not `JSONB`**: significant writes
    (order placed/transitioned, refund processed, stock adjusted) are recorded via
    `AuditService.record(actorEmail, action, entityType, entityId, payload)`, where
    `payload` is a small `Map<String,Object>` serialized with Jackson. A `TEXT` column
    keeps the schema portable and simple; the assignment doesn't require querying inside
    the payload, only filtering by `entityType`/`actorEmail`, which are their own indexed
    columns. Catalog/discount/coupon CRUD mutations are intentionally *not* audited — they
    aren't part of the checkout-triggered async pipeline the assignment calls out, and
    adding events for every admin CRUD service would be scope creep beyond what's tested.
33. **Caching is scoped to Category/Product catalog reads only**: `CacheConfig` wires a
    Caffeine `CacheManager` (5-minute TTL, 1000-entry cap) over `CategoryService.get/
    list/tree` and `ProductService.get/search`, evicted (`allEntries = true`) on every
    admin create/update/delete/activate for that entity. Discount, Coupon, and TaxClass
    reads are *not* cached (they're computed per-cart at pricing time, not "browsed" the
    way catalog listings are), and — matching the explicit requirement — no inventory
    read path is ever cached, so availability is always live.
34. **A shared Caffeine cache across the whole test suite required an explicit test-only
    fix**: `IntegrationTestBase` boots one shared `ApplicationContext` (and therefore one
    singleton `CacheManager`) reused across every `@SpringBootTest` class, while Zonky
    resets the embedded database (including auto-increment ids) between test *methods*.
    Without clearing the cache, a `ProductResponse` cached under id=1 by one test would
    leak into a completely unrelated test's fresh id=1 row. Fixed with a shared `@AfterEach`
    in `IntegrationTestBase` that clears every named cache — a test-only concern; the
    5-minute TTL is sufficient staleness protection in real deployments.
35. **Seed data lives behind a dedicated `seed` Spring profile**, separate from the
    `AdminAccountInitializer` that unconditionally guarantees an admin account exists.
    `DataSeeder` is idempotent via a single marker-email existence check (`customer1@hkecom.local`)
    and creates 2 warehouses, 2 warehouse-staff accounts, 2 customers, a 4-category tree,
    3 products with stock in both warehouses, one automatic discount, and one coupon code
    — enough to exercise every module end-to-end via Swagger UI without hand-crafting data.
    It never activates under the `test` profile, so it can't interfere with any test's DB
    state or idempotency assumptions.
36. **Swagger UI and the OpenAPI JSON document are intentionally public** (`/swagger-ui/**`,
    `/v3/api-docs/**` are `permitAll`) — they only describe the API's shape (paths, DTOs,
    the bearer-auth scheme), not live data, so requiring authentication to *view the docs*
    would be friction with no security benefit; every actual data endpoint still enforces
    its own RBAC.

## Testing

```bash
./mvnw test      # unit + integration tests (Zonky embedded Postgres, no Docker needed)
./mvnw verify    # same, plus the JaCoCo 100% line/branch/method coverage gate
```

Coverage report: `target/site/jacoco/index.html` after `verify`. The gate excludes only
the Spring Boot bootstrap class and Lombok-generated code (`lombok.config` marks
Lombok output so JaCoCo's `@Generated`-aware exclusion applies automatically).

Test layout:
- **Unit tests** (`*ServiceImplTest`, `*ListenerTest`): Mockito-mocked repositories/
  collaborators, one test per branch — every legal/illegal state transition, every
  validation failure, every RBAC guard edge case.
- **Integration tests** (`*ControllerIntegrationTest`, `*IntegrationTest`): full
  `@SpringBootTest` + MockMvc + Zonky embedded Postgres, database reset between test
  methods (`IntegrationTestBase`). Cover end-to-end API flows, RBAC matrices, and
  cross-module consistency (e.g. checkout → order → fulfillment → payment all agree).
- **Concurrency tests**: real multi-threaded `ExecutorService` + paired
  `CountDownLatch`s (a "ready" latch then a "go" latch) proving no-oversell on inventory
  reservation, no-double-redemption on coupon usage limits, and idempotency-key race
  safety on checkout — under genuine concurrent load, not simulated.

## Skills & Tools Used

Built with [Claude Code](https://claude.com/claude-code) driving the full implementation
from a finalized `CLAUDE.md` execution plan:
- **Plan mode** to lock in scope/architecture decisions (Spring Boot version, coverage
  strategy, the ~25-commit vertical-slice breakdown) before writing code.
- **Iterative phase-by-phase execution**, batching several commits' worth of code
  between full `mvnw verify` runs (to avoid re-running the embedded-Postgres suite after
  every file), then splitting the verified batch into separate, individually-described
  commits.
- **Persistent cross-session memory** (user preferences, standing feedback like the
  batch-then-split workflow, and project-specific technical findings like the Hibernate
  pessimistic-lock staleness bug) so later sessions could resume without re-deriving
  context.
- Direct file read/edit tools and `git`/`mvnw` via a sandboxed shell for all
  implementation, testing, and commit work — no code was hand-written outside this loop.

## Development log

1. Initialized an empty repo.
2. Created a generic Spring Boot Agents.md based on the guidelines shared in the
   project PDF; CLAUDE.md governs process, scope, and the commit-by-commit plan.
3. Finalized the feature scope (see CLAUDE.md "Finalized Feature Scope" checklist).
4. Implementation proceeds as ~25 vertical feature-slice commits, each carrying its own
   tests under an enforced 100% line/branch/method JaCoCo gate.
5. Cross-cutting batch (notifications, audit logging, Caffeine caching, OpenAPI/Swagger,
   demo seed data) landed as four verified commits; see assumptions 31-36.
6. Final documentation pass: this README, `docs/ai-development-notes.md` (development
   methodology and prompt log), and the assignment PDF checked in under `docs/`.
