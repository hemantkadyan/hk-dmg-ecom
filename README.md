# hk-dmg-ecom

E-Commerce Order Management System — DMG take-home assignment submission.

A feature-rich **modular monolith** backend API built with Spring Boot 3.5.x / Java 21 /
PostgreSQL. See [Agents.md](Agents.md) for the architecture & domain rules and
[CLAUDE.md](CLAUDE.md) for the finalized feature scope and execution plan used to drive
development.

> This README is finalized incrementally as features land; setup, architecture, and API
> documentation are completed in the final documentation commit.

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

## Development log

1. Initialized an empty repo.
2. Created a generic Spring Boot Agents.md based on the guidelines shared in the
   project PDF; CLAUDE.md governs process, scope, and the commit-by-commit plan.
3. Finalized the feature scope (see CLAUDE.md "Finalized Feature Scope" checklist).
4. Implementation proceeds as ~25 vertical feature-slice commits, each carrying its own
   tests under an enforced 100% line/branch/method JaCoCo gate.
