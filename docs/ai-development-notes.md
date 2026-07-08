# AI Development Notes

This project was built end-to-end in an extended Claude Code session. This file is the
"raw development artifact" record referenced in CLAUDE.md's submission checklist: the
assignment brief, the actual instructions given, and the working methodology.

- The original assignment brief is checked in at [`E-commerce Order Management.pdf`](E-commerce%20Order%20Management.pdf).
- The full session transcript (tool calls, file reads, intermediate reasoning) lives
  locally in Claude Code's session log and is not checked in here — at ~13 MB of
  interleaved tool payloads it isn't a readable artifact. What follows is a curated,
  chronological account of the actual instructions given, reconstructed from that
  session, which is the useful record of *how* the system was directed.

## How the session was driven

1. **Framing pass**: shared the assignment PDF and asked for an `Agents.md` (domain/tech
   rules, sourced from the PDF) and a separate `CLAUDE.md` (process/scope/execution plan)
   with no content overlap between the two.
2. **Architecture pivot**: pasted a detailed architecture proposal (modular monolith,
   local in-process async event bus via `ApplicationEventPublisher`, module boundary
   rules, a concurrency/atomicity/async requirements list) and asked for it to be folded
   into the finalized requirements.
3. **Scope lock-in**: worked through a `/plan`-mode round of clarifying questions (Spring
   Boot version, coverage-enforcement strategy) before approving a ~25-commit vertical
   execution plan — one feature slice per commit, each shipping its own tests under an
   enforced 100% JaCoCo line/branch/method gate.
4. **Iterative build-out**: repeated `"continue with rest of the things"` / `"continue"`
   instructions drove the implementation phase by phase (foundation → catalog/warehouse →
   inventory → pricing → cart → payment/checkout → orders/fulfillment → cross-cutting),
   with an explicit standing instruction to batch 3-4 commits' worth of code before
   running the full verify cycle, then split the batch into separate, well-described
   commits — to avoid re-running the (slow) embedded-Postgres verify suite after every
   single file.
5. **Process corrections**: two explicit git-identity corrections mid-session — first to
   set `user.name` to "Hemant Kumar" for all commits going forward, then to fix a
   specific historical commit's author email via `git filter-branch` after it was
   pointed out by hash.
6. **Final cross-cutting batch**: `"lets plan and finish the next set of commits in one
   go and verify them later at the end ... It should also have a detailed explainer
   report on the user flow and other details. But only after implementation"` — this
   drove the notifications/audit/caching/OpenAPI+seed-data batch (4 commits), verified
   once at the end via a full `mvnw verify` run (100% JaCoCo coverage, zero missed
   lines/branches/methods across the report), followed by this documentation pass and a
   separate visual walkthrough artifact of the finished system.

## Notable engineering findings surfaced during the session

Two non-obvious bugs were caught and fixed mid-build, both documented in detail as
README assumptions:

- **Hibernate pessimistic-lock staleness**: mixing `@Version` optimistic locking with
  `@Lock(PESSIMISTIC_WRITE)` queries on `InventoryItem` let a prior non-locking read in
  the same transaction return stale cached field values even after a genuine DB-level
  lock was acquired — reproduced deterministically via a real concurrent-checkout test,
  fixed by dropping `@Version` and force-refreshing locked entities.
- **Shared-cache test isolation**: adding Caffeine caching over Category/Product reads
  (assumption 33/34 in the README) leaked stale cached responses across unrelated test
  methods, because the Spring test context (and its singleton `CacheManager`) is reused
  across the whole suite while Zonky resets the embedded database's auto-increment ids
  between test methods — fixed with a shared cache-clearing `@AfterEach` in
  `IntegrationTestBase`.

## Methodology summary (for the video walkthrough)

- **Approach**: own the scoping decisions explicitly (CLAUDE.md's `[A]` tags), document
  every non-obvious call in README as it's made, never retrofit assumptions after the fact.
- **Tech stack reasoning**: Spring Boot 3.5 / Java 21 / PostgreSQL, modular monolith with
  one-way service-interface dependencies between packages (no shared JPA entities across
  module boundaries), Flyway for schema, Zonky embedded Postgres for integration tests
  (no Docker on the dev machine, so Testcontainers was swapped out for an engine-identical
  alternative).
- **Testing approach**: unit tests (Mockito) for every service branch, `@SpringBootTest`
  + MockMvc + Zonky integration tests for API/RBAC/lifecycle flows, and dedicated
  multi-threaded concurrency tests (`ExecutorService` + paired `CountDownLatch`s) proving
  no-oversell, no-double-redemption, and correct fulfillment-aggregation locking under
  genuine concurrent load — all under a 100% JaCoCo gate enforced on every commit.
