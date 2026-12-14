# Project: bpm-engine

Enterprise Business Process & SLA Orchestration Engine.

## Source of Truth

- Architecture & Tech Stack: `@README.md`
- Technical Specifications, DB Schema, & API Contracts: `@docs/TRD.md`
- Functional Scope & Acceptance Criteria: `@docs/USER_STORIES.md`
- Diagrams, Transaction Boundaries, Concurrency & ADRs: `@docs/SYSTEM_DESIGN.md`

## Engineering Rules (Strict)

1. **Tech Stack:** Java 21, Spring Boot 3.x, Camunda Platform 7 (BPMN 2.0), PostgreSQL, Flyway, RabbitMQ (3-Queue Pattern: Work, Retry with TTL/Backoff, DLQ).
2. **Data Integrity:** Always implement the **Transactional Outbox Pattern** for publishing events. Never publish directly to RabbitMQ inside a business transaction without an outbox record.
3. **Concurrency & Resilience:** Enforce `X-Idempotency-Key` on all write (`POST`) endpoints, Optimistic Locking (`@Version`) on stateful entities, and RFC 7807 `ProblemDetail` for error responses.
4. **Testing Discipline:** Write unit tests (JUnit 5 + Mockito) and integration tests (Testcontainers for PostgreSQL & RabbitMQ) for every User Story before marking it complete.

## Package Structure (Strict)

Layered by technical role under `com.bpmengine` (see README "Struktur Repositori"); tests mirror main.

- Entry points: `controller/` (REST), `connector/` (RabbitMQ publishers/listeners), `scheduler/` (`@Scheduled` jobs)
- Orchestration: `activity/` (BPMN `JavaDelegate`s and listeners)
- Business logic: `service/` (+ `factory/`, `handlers/`, `validation/` only when needed)
- Data & integration: `entity/`, `repository/`, `adapter/` (external HTTP clients; + `specification/`, `projection/` only when needed)
- Support: `dto/`, `mapper/` (when needed), `constant/` (enums), `exception/` (exceptions + `GlobalExceptionHandler`), `config/`, `utils/`
- Create a package only when it gets its first class. Never put employer or client names in package names or files.

## Git Workflow (Strict)

- The owner does **all** git write operations manually: creating/switching branches, `git add`, commit, push, merge, rebase, tag, and opening or updating Pull Requests.
- Claude must **never** run those commands or use GitHub tools/`gh` to create branches, commits, or PRs, even when a skill or workflow suggests it.
- Allowed: read-only git commands (`git status`, `git diff`, `git log`, `git show`, `git branch --list`).
- At the end of each step, Claude may **suggest** a branch name and a Conventional Commit message (e.g. `feat(us-01): ...`) for the owner to use.
