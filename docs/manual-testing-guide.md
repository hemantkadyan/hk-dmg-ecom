# Manual Testing Guide (Swagger UI)

A copy-pasteable walkthrough of the happy path — checkout → auto-confirm → pack/ship/deliver
→ delivered → return — using `http://localhost:8080/swagger-ui/index.html`. Boot the app
first (see [README's Setup & Run](../README.md#setup--run)); no seed profile needed, this
guide creates everything it uses.

## 1. Get an admin token and authorize

**`POST /api/v1/auth/login`**
```json
{
  "email": "admin@hkecom.local",
  "password": "ChangeMe123!"
}
```
Copy the `token` value from the response. Click **Authorize** (top right of Swagger UI) and
paste just the raw token (no `Bearer ` prefix — the bearer scheme adds that for you). This
authorizes every subsequent request in the UI until you re-run Authorize.

## 2. Set up catalog + stock (as admin)

**`POST /api/v1/categories`**
```json
{ "name": "Demo Electronics", "parentId": null }
```
Note the `id` in the response → `categoryId`.

**`POST /api/v1/products`**
```json
{
  "sku": "DEMO-SKU-1",
  "name": "Demo Widget",
  "description": "Swagger walkthrough test product",
  "price": 100.00,
  "categoryId": 1
}
```
Note the `id` → `productId`. (Use the real `categoryId` you got above.)

**`POST /api/v1/warehouses`**
```json
{ "name": "Demo Warehouse", "address": "1 Demo St" }
```
Note the `id` → `warehouseId`.

**`POST /api/v1/inventory/warehouses/{warehouseId}/products/{productId}/adjust`** (path params, not body)
```json
{ "quantityChange": 50, "reason": "Initial stock" }
```

## 3. Register and switch to a customer

**`POST /api/v1/auth/register`**
```json
{
  "email": "demo.customer@example.com",
  "password": "Password123!",
  "fullName": "Demo Customer"
}
```
Copy the `token`, click **Authorize** again, replace the pasted value with this customer token.

## 4. Browse, cart, checkout (as customer)

**`GET /api/v1/products?name=Demo`** — confirm it shows up.

**`GET /api/v1/products/{productId}/availability`** — confirm `available: 50`.

**`POST /api/v1/cart/items`**
```json
{ "productId": 1, "quantity": 2 }
```

**`GET /api/v1/cart`** — see the priced breakdown (subtotal/tax/grand total).

**`POST /api/v1/checkout`** — this one needs a **header**, not just a body. In Swagger UI
there's an `Idempotency-Key` field above the request body — put any unique string there
(e.g. `demo-key-1`).
```json
{
  "shippingAddress": "1 Demo Ave",
  "couponCode": null,
  "cardNumber": "4111111111111111"
}
```
Response has `status: "PLACED"` and an `id` → this is your `orderId`.

To exercise the decline path instead, use card number `4000000000000002` — checkout
returns 422 and nothing is created (no order, no reservation).

## 5. Watch it move on its own

**`GET /api/v1/orders/{orderId}`** — re-run this a couple of seconds after checkout;
`status` flips to `CONFIRMED` on its own (async fulfillment routing).

**`GET /api/v1/orders/{orderId}/history`** — shows both transitions with actor `SYSTEM`.

**`GET /api/v1/notifications`** (still as customer) — see the `ORDER_PLACED` and
`ORDER_STATUS_CHANGED` notifications.

## 6. Fulfill it (switch Authorize back to the admin token)

**`GET /api/v1/fulfillment/warehouses/{warehouseId}/queue`** — see the `PENDING`
assignment, note its `id` → `assignmentId`.

**`POST /api/v1/fulfillment/warehouses/{warehouseId}/assignments/{assignmentId}/pack`**
**`POST /api/v1/fulfillment/warehouses/{warehouseId}/assignments/{assignmentId}/ship`**
**`POST /api/v1/fulfillment/warehouses/{warehouseId}/assignments/{assignmentId}/deliver`**
— no body needed on any of these. Re-check `GET /orders/{orderId}` between steps; it
tracks the assignment. `ship` is the step that actually deducts stock (check
`GET /inventory/warehouses/{warehouseId}/low-stock` before/after if you want to see it).

## 7. See it all tied together (as admin)

**`GET /api/v1/audit-log`** — every write above (stock adjusted, order placed, status
changes) shows up with actor/action/payload. Optional filters: `?entityType=Order` or
`?actorEmail=admin@hkecom.local`.

## 8. Return flow (continuing from a `DELIVERED` order)

Switch Authorize back to the **customer** token.

**`POST /api/v1/orders/{orderId}/returns`**
```json
{
  "reason": "changed mind",
  "items": [
    { "productId": 1, "quantity": 1 }
  ]
}
```
This is a *partial* return — 1 of the 2 units ordered. Note the `id` → `returnId`.
Response `status: "REQUESTED"`.

Switch Authorize back to **admin**.

**`POST /api/v1/returns/{returnId}/approve`** — `status: "APPROVED"`.

**`POST /api/v1/returns/{returnId}/receive`** — `status: "RECEIVED"`, restocks the
returned unit (check the low-stock/adjust ledger if you want to see the restock entry).

**`POST /api/v1/returns/{returnId}/refund`** — `status: "REFUNDED"`, with
`refundAmount` proportional to the returned quantity (half the order's line total here,
since 1 of 2 units was returned). The order itself only moves to `RETURNED` once *every*
line across *every* return request on it has been refunded — a single partial return on
a multi-line order leaves the order at `DELIVERED`.

## Other things worth trying

- **RBAC**: hit `GET /api/v1/audit-log` as the customer token → expect `403`. Hit any
  `/api/v1/...` endpoint with no Authorize token set → expect `401`.
- **Idempotency**: re-run the same `POST /checkout` with the same `Idempotency-Key` and
  body → returns the *same* order (`201`), doesn't create a duplicate.
- **Cancellation**: on a fresh order still at `PLACED`/`CONFIRMED` (before packing),
  `POST /api/v1/orders/{orderId}/cancel` as the customer releases the reservation and
  auto-refunds.
- **Cross-warehouse staff denial**: create a second warehouse and a staff account bound
  to it (`POST /api/v1/warehouses/{id}/staff`), then try hitting the *first* warehouse's
  fulfillment queue with that staff's token → expect `403`.
