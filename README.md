# Sports Event Tracker

A Java/Spring Boot microservice that tracks "live" sports events. For each
event flagged live, it polls an external scoring API every 10 seconds,
transforms the response into a domain message, and publishes it to a Kafka
topic. Status updates flip events between live and not-live via a REST endpoint.

Built as a home assignment. Designed to be production-shaped without going past
what the spec asks for: idempotent state transitions, bounded retries on
transient failures, structured logging and observability

---

## Stack

- Java 21, Spring Boot 3.3.x, Maven
- Spring Kafka
- Resilience4j (retry on transient errors only)
- SLF4J + Logback for observability (every state change is logged)
- JUnit 5, Mockito, Spring Kafka Test

---

## Prerequisites

You'll need the following installed locally:

- **JDK 21** — the project targets Java 21 (`<java.version>21</java.version>`
  in `pom.xml`). A JDK is required (not just a JRE) since Maven needs
  `javac` to compile.
- **Maven 3.6.3+** — Spring Boot 3.3's parent POM requires it; Maven 3.9.x
  is the current stable line. Verify with `mvn -v`.
- **Docker** with **Docker Compose v2** — used to run the Kafka broker
  (and optionally Kafka UI) locally. The compose file uses the modern
  `docker compose` syntax (v2).

Ports that need to be free: `8080` (Spring Boot app), `9092` (Kafka), and
optionally `8081` (Kafka UI).

---

## Running it

### 1. Start Kafka

```bash
docker compose up -d kafka
```

Optional: also start a Kafka UI at <http://localhost:8081>:

```bash
docker compose up -d
```

### 2. Run the service

```bash
mvn spring-boot:run
```

The app listens on `http://localhost:8080`. The default config points the
external scoring API at the in-process `MockScoreController` so the demo
runs end-to-end with no external service.

### 3. Drive it

Mark an event live:

```bash
curl -X POST http://localhost:8080/api/events/status \
  -H 'Content-Type: application/json' \
  -d '{"eventId":"match-42","status":"live"}'
```

Watch the logs — you should see a tick every 10 seconds, a successful
fetch from `/mock/score`, and a publish to the `sports.events.scores` topic.

Mark it not-live:

```bash
curl -X POST http://localhost:8080/api/events/status \
  -H 'Content-Type: application/json' \
  -d '{"eventId":"match-42","status":"not live"}'
```

Polling stops immediately on the next tick boundary.

### 4. Watch the topic

If you started the Kafka UI (port 8081), browse to it and inspect the
`sports.events.scores` topic. From the CLI inside the broker container:

```bash
docker exec -it sports-event-kafka kafka-console-consumer.sh \
  --bootstrap-server localhost:9092 \
  --topic sports.events.scores --from-beginning
```

---

## Running tests

```bash
mvn test
```
---

## Design notes

### State

Live events are tracked in a `ConcurrentHashMap<eventId, ScheduledFuture<?>>`
inside `EventLifecycleService`. All mutations go through `compute()`, which
holds a per-key lock inside the map so the read-then-schedule sequence is
atomic. That prevents two concurrent LIVE updates from both creating
schedules and leaking one of them.

### Idempotency

Two layers, each at a different boundary:

1. **Status endpoint:** repeating the same status is a no-op — duplicate
   LIVE doesn't double-schedule, duplicate NOT_LIVE doesn't error.
2. **Kafka producer:** `enable.idempotence=true` + `acks=all` means
   broker-side retries by the producer can't introduce duplicates.

### Cadence: "every 10s, skip if busy"

The scheduler uses `scheduleAtFixedRate(10s)` for a strict wall-clock
cadence. To prevent pile-up under a slow upstream, each tick begins with
`inFlight.compareAndSet(false, true)`. If the previous tick is still
running when the next is due, the new tick logs a warn, increments
`event_tracker.tick.skipped{reason=overlap}`, and returns immediately.

Net result: at most one tick per event runs concurrently. Bounded thread
usage regardless of upstream behavior.

### Failure handling

External API call (`ScoreFetcher`):

- Bounded HTTP timeouts: 2s connect, 3s read.
- Resilience4j retry: max 2 attempts (initial + 1 retry), exponential
  backoff capped at 1.5s, retries **only** on `TransientFetchException`
  (wraps 5xx, IO errors, read timeouts). 4xx is non-retryable — surfaces
  as `IllegalStateException`. The 2-attempt cap keeps the worst-case tick
  duration well under the 10s scheduler cadence so we don't routinely
  trigger the in-flight skip path.
- On exhaustion: log warn at the polling task. No message published —
  stale data is worse than a gap on a score topic.

Kafka publish (`ScorePublisher`):

- Producer has its own retries plus idempotent semantics.
- The async `whenComplete` handler logs success/failure and increments
  publish counters. A publish failure does not propagate back into the
  polling task — the next tick (10s later) tries again.

### Input validation and error responses

Request body is validated by Bean Validation (`@Valid` on the controller).
`eventId` is `@NotBlank` and bounded to `@Size(max=128)` so junk input can't
bloat the in-memory map keys or Kafka partition keys. `status` is `@NotNull`
and accepts exactly two case-sensitive string values — `"live"` or
`"not live"`. Anything else surfaces as a 400
with `message: "Unknown event status: '…'. Must be 'live' or 'not live'"`.

A single `@RestControllerAdvice` (`GlobalExceptionHandler`) maps all errors
to a consistent `ApiError` envelope:

```json
{
  "timestamp": "2026-05-02T10:21:33Z",
  "status": 400,
  "error": "Bad Request",
  "message": "Validation failed",
  "path": "/api/events/status",
  "fieldErrors": [
    { "field": "eventId", "message": "must not be blank" }
  ]
}
```

Three handlers cover the cases that actually surface:

- `MethodArgumentNotValidException` → 400 with per-field details.
- `HttpMessageNotReadableException` → 400 (catches malformed JSON and the
  `IllegalArgumentException` thrown from `EventStatus.fromJson` for
  unknown status values).
- `Exception` (fallback) → 500 with a sanitized message; the full stack
  trace lands in the logs.

### Cancellation race

When an event flips live → not-live, the scheduled future is cancelled
with `cancel(false)` — the polling thread is **not** interrupted. A tick
that's already past the in-flight CAS will run to completion and may
publish one trailing message. That's accepted as a deliberate trade-off:
interrupting mid-publish risks half-acked messages and is more complex
than the upside warrants.

### Observability via logs

SLF4J 2.x with Logback and Spring Boot's default console pattern. Every
state change and every tick produces a log line — `Tick start for event=…`,
`Tick complete for event=… score=… elapsed_ms=…`, `Tick failed for
event=…`, `Tick skipped`, `Activating polling for event=…`,
`Deactivating polling for event=…`, `Published event=… messageId=…`,
`Publish failed for event=… messageId=…`.

Critical log statements use SLF4J 2.x's fluent API to attach structured
key-value pairs alongside the human-readable message:

```java
log.atInfo()
   .setMessage("Tick complete for event={}: score={} elapsed_ms={}")
   .addArgument(eventId).addArgument(score).addArgument(elapsedMs)
   .addKeyValue("eventId", eventId)
   .addKeyValue("score", score)
   .addKeyValue("elapsedMs", elapsedMs)
   .log();
```

The structured fields (`eventId`, `messageId`, `score`, `elapsedMs`,
`action`, `reason`, `topic`/`partition`/`offset` on publish) are attached
to every relevant log event. They're not yet rendered in the console
output today — Spring Boot 3.3's default pattern doesn't include `%kvp`,
so kv pairs would be silently dropped if we relied on them alone. To
keep the console readable we deliberately keep the same values in the
message template via `{}` + `addArgument(...)`. Any swap to a structured
encoder later (`logstash-logback-encoder`, Spring Boot 3.4's built-in
`logging.structured.format.console=ecs`, etc.) picks up the kv pairs
automatically without touching call sites.

In production this would be supplemented with Micrometer counters and
an Actuator endpoint plus a JSON-formatting encoder; for the assignment
it's deliberately log-only.

---

## AI usage

This solution leans heavily on AI assistance — by my own estimate, roughly
**80% of the code was AI-generated and 20% was hand-written or hand-edited**.
Given the 90-minute target and the breadth of the spec (HTTP, scheduling,
HTTP client + retries, Kafka, tests, README, design notes), that ratio was
the realistic path to delivering something production-shaped rather than a
half-finished sketch. The AI assistant used was Anthropic's **Claude**, run
with file-editing and shell access for a tight feedback loop.

The work was structured deliberately, not a stream-of-consciousness chat.
Before any code was generated, I wrote down what the spec required, the
special handling I wanted (in-memory state, idempotent transitions,
bounded retries, the "skip if busy" cadence, cancellation semantics), and
my own initial design thinking. That document seeded the conversation —
the AI was solving a problem I'd already framed, not inventing one.

The design discussion then ran through two reusable workflows ("skills").
A **brainstorming** skill surfaced trade-offs around scheduling
(`scheduleAtFixedRate` vs `scheduleWithFixedDelay`), retry budgets, the
cancellation race, and how to model state. A **grill-me** skill explicitly
forbade the AI from assuming anything I hadn't confirmed — which caught a
lot of plausible-but-wrong defaults early. For example, when sketching
state it reached for a database, which I corrected to in-memory per the
spec; when designing retry it implied a circuit breaker, which I deferred.
The AI then scaffolded the implementation — `pom.xml`, `application.yml`,
bean wiring, the polling task, the publisher, controller advice, test
classes. I reviewed every file, re-prompted for fixes where
the output over-engineered or under-specified, and ran the tests against
the generated code to confirm error paths and retry semantics actually
behaved correctly, not just compiled.

Where AI accelerated me most: Spring Boot wiring (the `KafkaTemplate`
lifecycle, slice-test annotations like `@WebMvcTest`, autoconfiguration),
Mockito setup and dependency wiring, Resilience4j retry config, and modern
Java syntax (records, switch expressions, the SLF4J 2.x fluent API). All
of these I would otherwise have spent time Googling. What I deliberately
drove personally: the design choices the spec didn't make for me
(in-memory state, narrow `EventStatus` parsing, the retry budget math), the test strategy
decisions, and the README narrative. I
also pushed back on suggestions that grew scope — proposed circuit
breaker, DLQ, database persistence — which all became "what I'd do next"
entries rather than implementation.

The output isn't 100%. Sticking to
the 90-minute target meant choosing depth on the core requirements over
breadth. Overall it was a collaborative effort, and after the iterative
tweaking and review I'm confident of the implementation.
