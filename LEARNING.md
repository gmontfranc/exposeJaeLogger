# Learning notes

This project is a playground. Each section explains **what** a concept is, **why** it's used here, **where** to find
it in the repo, and links to the official docs. Sections build on Java/Spring/Angular knowledge, with comparisons
where they help.

---

## 1. Architecture at a glance

```mermaid
flowchart LR
  Browser["React SPA<br/>(Vite dev server or nginx)"] -- "GET /api/characters/..." --> API["RunsController<br/>ResilienceController"]
  API --> Service["DeathTrackerService<br/>ResilienceService"]
  Service --> Reports["ReportService<br/>(decides: memory, DB or API)"]
  Reports --> Cache["Caffeine<br/>(report lists, 5 min)"]
  Reports --> DB[("H2 file DB<br/>reports + deaths")]
  Reports --> Client["GraphQlWarcraftLogsClient"]
  Client -- "client_credentials" --> Token["warcraftlogs.com/oauth/token"]
  Client -- "GraphQL POST + Bearer token" --> WCL["warcraftlogs.com/api/v2/client"]
```

- The browser only ever talks to **our** backend (same origin through a proxy, so no CORS and no secrets in the browser).
- The backend holds the Warcraft Logs credentials and translates a few batched GraphQL queries into one simple REST
  response.
- [`ReportService`](backend/src/main/java/dev/exposejae/deathtracker/reports/ReportService.java) is the single place
  that decides whether data comes from memory, from the database or from Warcraft Logs (see 2.4 and 2.12).

---

## 2. Backend (Spring Boot 3, Java 21)

### 2.1 Spring for GraphQL **client** (`HttpSyncGraphQlClient`)
- **What:** Spring for GraphQL is mostly known for building GraphQL *servers*, but it also ships a *client*.
  `HttpSyncGraphQlClient` (since 1.3) runs on top of the blocking `RestClient`. `HttpGraphQlClient` is the reactive
  (`WebClient`) variant.
- **Why:** Warcraft Logs only offers a GraphQL API. The client sends the query and variables, then lets you pick a
  path in the response (`response.field("characterData.character")`) and map it to a Java type with Jackson (`toEntity`).
- **Where:** [`WarcraftLogsClientConfig`](backend/src/main/java/dev/exposejae/deathtracker/config/WarcraftLogsClientConfig.java),
  [`GraphQlWarcraftLogsClient`](backend/src/main/java/dev/exposejae/deathtracker/wcl/GraphQlWarcraftLogsClient.java).
- **Gotchas:**
  - GraphQL almost always answers **HTTP 200**, even for errors. Errors are in the `errors` array of the body, so check
    `response.getErrors()` and handle `null` fields.
  - `table(dataType: Deaths)` returns a **JSON scalar**: GraphQL treats it as an opaque blob, so you map it with your own
    records ([`WclModel.DeathsTable`](backend/src/main/java/dev/exposejae/deathtracker/wcl/WclModel.java)).
- **Docs:** [Spring for GraphQL client](https://docs.spring.io/spring-graphql/reference/client.html),
  [Warcraft Logs API docs](https://www.warcraftlogs.com/v2-api-docs/warcraft/).

### 2.2 OAuth2 client credentials with Spring Security
- **What:** In the *client credentials* grant, an application authenticates **as itself** (no end user): it POSTs its
  client id/secret to the token endpoint and receives an access token, which it sends as `Authorization: Bearer ...`.
- **Why:** That's how Warcraft Logs' public ("client") API is protected.
- **How it works here:**
  1. `spring.security.oauth2.client.registration.wcl.*` in [`application.yml`](backend/src/main/resources/application.yml)
     describes the client. Spring Boot turns it into a `ClientRegistrationRepository`.
  2. `AuthorizedClientServiceOAuth2AuthorizedClientManager` obtains the token, caches it in memory and refreshes it
     when it expires. The "service" variant works outside of an HTTP request (for example in a background thread).
  3. [`OAuth2BearerTokenInterceptor`](backend/src/main/java/dev/exposejae/deathtracker/config/OAuth2BearerTokenInterceptor.java)
     is a `RestClient` interceptor that adds the header. Spring Security 6.4+ ships `OAuth2ClientHttpRequestInterceptor`,
     which does the same. The hand-written one keeps the mechanics visible.
- **Side effect worth knowing:** adding `spring-boot-starter-oauth2-client` also turns on Spring Security for *incoming*
  requests (everything would require login). [`SecurityConfig`](backend/src/main/java/dev/exposejae/deathtracker/config/SecurityConfig.java)
  opens the API up explicitly.
- **Docs:** [Spring Security OAuth2 Client](https://docs.spring.io/spring-security/reference/servlet/oauth2/client/index.html),
  [Client credentials grant (RFC 6749 §4.4)](https://datatracker.ietf.org/doc/html/rfc6749#section-4.4).

### 2.3 Keeping secrets out of a public repo
- Credentials come from env vars `WCL_CLIENT_ID` / `WCL_CLIENT_SECRET` (`${WCL_CLIENT_ID:}` placeholders in YAML).
- For local runs, `spring.config.import: optional:file:.env[.properties]` lets Spring Boot read a git-ignored `.env`
  file. The `[.properties]` suffix tells Boot which format the file uses.
- `.env` is in [`.gitignore`](.gitignore). Only [`.env.example`](.env.example) with fake values is committed.
- Docker Compose uses `${WCL_CLIENT_ID:?message}`, so it **fails fast** with a clear message if the variable is missing.
- Extra safety: enable GitHub *secret scanning* and *push protection* on the repo.
- **Docs:** [Externalized configuration](https://docs.spring.io/spring-boot/reference/features/external-config.html),
  [Compose interpolation](https://docs.docker.com/compose/how-tos/environment-variables/variable-interpolation/).

### 2.4 Caching: memory for what changes, a database for what doesn't
- **What:** two layers.
  - **Caffeine** (in-memory, [`CacheConfig`](backend/src/main/java/dev/exposejae/deathtracker/config/CacheConfig.java)):
    the character's *report list* for 5 minutes (it changes whenever they upload a new log), and the season zones
    for 12 hours (`@Cacheable` on `GraphQlWarcraftLogsClient.zones()`).
  - **The H2 database** (2.12) for report details and death tables, which never change once a report is finished.
- **Why:** Warcraft Logs rate-limits clients by *points per hour*, and every request costs time. The first version
  only had `@Cacheable` results in memory: lost on every restart, keyed by the exact `limit`, so asking for 25 reports
  after 10 re-downloaded everything, and one deaths query per run.
- **How a search works now** (see [`ReportService`](backend/src/main/java/dev/exposejae/deathtracker/reports/ReportService.java)):
  1. Report list: from Caffeine if a cached list is long enough. Asking for 10 after 25 just slices the cached
     list; asking for more pages through the API (`page: 2, 3, ...`).
  2. Report details: loaded from the DB. Only reports never seen before (or that grew since, because the log was
     still live) are fetched, 10 per request, the requests running in parallel.
  3. Deaths: from the DB, else one request per report for all of its matching fights.
  A repeat search therefore costs one cheap list query (or zero within 5 minutes), even after a restart.
- **Programmatic cache access:** the list cache isn't `@Cacheable` because the lookup is smarter than "same key →
  same value" (a longer list can answer a shorter request). `CacheManager.getCache(name)` gives the same cache
  object Spring uses for annotations.
- **Gotchas:**
  - `@Cacheable` works through a **proxy**, so calling a cached method from *the same class* (`this.method()`)
    bypasses the cache. That's one reason the client is a separate bean from the service.
  - Exceptions are not cached, which is the behaviour we want for "character not found" or rate-limit errors.
  - The service lower-cases name, realm and region so `Jae` and `jae` share one cache entry.
  - Inspect caches at `/actuator/caches` and hit/miss metrics at `/actuator/metrics/cache.gets` (`recordStats()` enables them).
- **Docs:** [Spring Boot caching](https://docs.spring.io/spring-boot/reference/io/caching.html),
  [Caffeine](https://github.com/ben-manes/caffeine/wiki).

### 2.5 Java records
- **What:** `record Foo(int a, String b) {}` gives you an immutable data carrier with constructor, accessors (`a()`),
  `equals`/`hashCode`/`toString`. It's like a Lombok `@Value` built into the language.
- **Where:** API DTOs in [`RunsResponse`](backend/src/main/java/dev/exposejae/deathtracker/runs/RunsResponse.java),
  Warcraft Logs models in `WclModel`, and `@ConfigurationProperties` in
  [`WclProperties`](backend/src/main/java/dev/exposejae/deathtracker/config/WclProperties.java) (with `@DefaultValue`).
- Jackson serializes and deserializes records out of the box. `@JsonIgnoreProperties(ignoreUnknown = true)` makes the
  mapping tolerant to new fields in the external API.
- **Docs:** [JEP 395: Records](https://openjdk.org/jeps/395).

### 2.6 Virtual threads (Project Loom)
- **What:** Lightweight threads managed by the JVM. Blocking a virtual thread on I/O is cheap, so the simple
  "one thread per task" style scales without reactive code.
- **Where:**
  - `spring.threads.virtual.enabled: true` makes Tomcat handle each request on a virtual thread.
  - [`ReportService.inParallel`](backend/src/main/java/dev/exposejae/deathtracker/reports/ReportService.java)
    runs independent API calls concurrently with `Executors.newVirtualThreadPerTaskExecutor()`: the report-detail
    batches, and in `DeathTrackerService.findRuns` one deaths request per report.
    Try-with-resources on an `ExecutorService` (Java 19+) waits for every task before closing. `ExecutionException`
    is unwrapped so callers see the original exception.
- **Trade-off:** parallel calls finish faster but spend the API rate-limit budget faster too. Caching and batching
  soften that. A `Semaphore` would be the next step to cap concurrency.
- **Docs:** [JEP 444: Virtual Threads](https://openjdk.org/jeps/444),
  [Spring Boot virtual threads](https://docs.spring.io/spring-boot/reference/features/task-execution-and-scheduling.html).

### 2.7 Validation and error handling (ProblemDetail)
- Bean Validation annotations (`@Pattern`, `@Min`, `@Max`, `@NotBlank`) placed **directly on controller parameters**
  trigger Spring MVC's built-in method validation (6.1+). Invalid input → `400` without extra code. See
  [`RunsController`](backend/src/main/java/dev/exposejae/deathtracker/runs/RunsController.java).
- [`ApiExceptionHandler`](backend/src/main/java/dev/exposejae/deathtracker/web/ApiExceptionHandler.java)
  (`@RestControllerAdvice` extending `ResponseEntityExceptionHandler`) maps domain exceptions to **RFC 9457 Problem
  Details** (`{ "title", "status", "detail" }`). The frontend shows `detail` to the user.
- **Docs:** [Spring MVC error responses](https://docs.spring.io/spring-framework/reference/web/webmvc/mvc-ann-rest-exceptions.html),
  [Method validation](https://docs.spring.io/spring-framework/reference/web/webmvc/mvc-controller/ann-validation.html).

### 2.8 Ports and adapters (light)
- The service depends on the [`WarcraftLogsClient`](backend/src/main/java/dev/exposejae/deathtracker/wcl/WarcraftLogsClient.java)
  **interface**, not the GraphQL implementation. Swapping the implementation (another API, a fake in tests) doesn't
  touch business logic.

### 2.9 Testing the backend
- **Unit tests with hand-written fakes, no Spring:**
  [`DeathTrackerServiceTest`](backend/src/test/java/dev/exposejae/deathtracker/runs/DeathTrackerServiceTest.java)
  wires the real `ReportService` to [`FakeWarcraftLogsClient`](backend/src/test/java/dev/exposejae/deathtracker/reports/FakeWarcraftLogsClient.java)
  (records every call it gets) and [`InMemoryReportStore`](backend/src/test/java/dev/exposejae/deathtracker/reports/InMemoryReportStore.java)
  (a `HashMap` pretending to be the database). So tests can assert *how many* API calls were made: "a second
  search after a restart makes no deaths call", "10 reports after 25 makes no list call".
  Fakes vs Mockito: a fake is real, tiny, reusable code; it reads better than `when(...).thenReturn(...)` chains once
  several tests share the same behaviour.
  `@ParameterizedTest` + `@CsvSource` cover many inputs in a few lines.
- **Pure functions are the easiest to test:**
  [`ResilienceCalculatorTest`](backend/src/test/java/dev/exposejae/deathtracker/resilience/ResilienceCalculatorTest.java)
  feeds plain `KeyRun` records (no API, no Spring) and checks the numbers, including the "vacation" example.
- **Full-stack test with WireMock:** [`ApiIntegrationTest`](backend/src/test/java/dev/exposejae/deathtracker/ApiIntegrationTest.java)
  boots the whole app (`@SpringBootTest` + `MockMvc`) and points both the token URL and the GraphQL URL at a local
  WireMock server (`@DynamicPropertySource`). Stubs match on the GraphQL *operation name*
  (`matchingJsonPath("$.query", containing("query FightDeaths"))`). It checks the real OAuth2 flow (Bearer header),
  JSON mapping, that data survives a cache clear (it's in the DB), 404 and 400 handling, with no real credentials.
  It uses an in-memory H2 (`jdbc:h2:mem:`) and empties the tables in `@BeforeEach`, so tests don't leak into each other.
- **Docs:** [Spring Boot testing](https://docs.spring.io/spring-boot/reference/testing/index.html),
  [WireMock](https://wiremock.org/docs/), [JUnit 5 parameterized tests](https://junit.org/junit5/docs/current/user-guide/#writing-tests-parameterized-tests).

### 2.10 Deriving a domain status from external API fields
- Warcraft Logs doesn't have a "timed / depleted / abandoned" field. Each `ReportFight` exposes `kill` (the key was
  finished) and `keystoneBonus` (how many levels the key was upgraded: 1-3 when timed).
  [`DeathTrackerService.status`](backend/src/main/java/dev/exposejae/deathtracker/runs/DeathTrackerService.java)
  turns them into our own `enum RunStatus { TIMED, DEPLETED, INCOMPLETE }`:
  - `kill != true` → `INCOMPLETE`
  - otherwise `keystoneBonus > 0` → `TIMED`
  - else `DEPLETED`
- Why an enum and not pass-through booleans: the frontend gets one meaningful value instead of having to reimplement
  the rule. Jackson writes a Java enum as its name (`"TIMED"`), which maps nicely to a TypeScript string union
  (`type RunStatus = "TIMED" | "DEPLETED" | "INCOMPLETE"` in [`lib/api.ts`](frontend/src/lib/api.ts)).
- Nullable wrappers (`Boolean kill`, `Integer keystoneBonus` in `WclModel.Fight`) because external fields can be absent.
  `Boolean.TRUE.equals(kill)` is a null-safe check.
- Tested with `@CsvSource(nullValues = "null", ...)`, which lets a CSV cell stand for `null`.
- **Docs:** [WCL v2 `ReportFight` schema](https://www.warcraftlogs.com/v2-api-docs/warcraft/reportfight.doc.html).

### 2.11 Maven wrapper
- `./mvnw` downloads the Maven version pinned in `.mvn/wrapper/maven-wrapper.properties`, so everyone uses the same
  Maven without installing it. This repo has a small hand-written wrapper script. `mvn wrapper:wrapper` regenerates the
  official one.
- **Docs:** [Maven Wrapper](https://maven.apache.org/wrapper/).

### 2.12 Persistence: embedded H2 + Flyway + `JdbcClient`
- **What:**
  - **H2** is a Java database that runs *inside* the app. `jdbc:h2:file:./data/death-tracker` keeps it in a file, so
    there's no database server to install, yet data survives restarts.
  - **Flyway** applies versioned SQL scripts (`V1__report_cache.sql`, `V2__...`) on startup and records which ran in a
    `flyway_schema_history` table: the schema is versioned in git like code. Think Liquibase, simpler.
  - **`JdbcClient`** (Spring 6.1) is the fluent successor of `JdbcTemplate`:
    `jdbc.sql("SELECT ...").param("code", code).query(String.class).optional()`.
- **Where:** [`V1__report_cache.sql`](backend/src/main/resources/db/migration/V1__report_cache.sql),
  [`ReportStore`](backend/src/main/java/dev/exposejae/deathtracker/reports/ReportStore.java) (the port) and
  [`JdbcReportStore`](backend/src/main/java/dev/exposejae/deathtracker/reports/JdbcReportStore.java) (the adapter),
  datasource in [`application.yml`](backend/src/main/resources/application.yml).
  In Docker the file lives in the `backend-data` **named volume** (`DATA_DIR=/data`); locally in the git-ignored `./data`.
- **Design choices:**
  - **Store JSON, not a normalized schema.** We only ever look reports up by code and never query inside them, so
    one `payload CLOB` column with the Jackson-serialized record is enough. Adding a field to the records needs no migration.
  - **Cache invalidation via versioning.** A report can still grow while someone logs live. Each row stores the
    report's `end_time`, and a row is only reused when it matches the `endTime` in the (fresh) report list. A new
    `endTime` = a new version = refetch. Death rows carry the same `report_end_time`.
  - **No JPA:** for "save a blob, load a blob by key", `JdbcClient` and 20 lines of SQL are simpler than entities.
    Good contrast if you know Spring Data JPA.
  - **MERGE:** `MERGE INTO report KEY (code) VALUES (...)` is H2's upsert. PostgreSQL would use `INSERT ... ON CONFLICT`.
- **Switching to PostgreSQL later:** add a `postgres` service to Compose, the `postgresql` driver and
  `flyway-database-postgresql`, change `spring.datasource.url`, and adapt the upsert.
- **Docs:** [H2](https://www.h2database.com/html/features.html),
  [Flyway with Spring Boot](https://docs.spring.io/spring-boot/how-to/data-initialization.html#howto.data-initialization.migration-tool.flyway),
  [JdbcClient](https://docs.spring.io/spring-framework/reference/data-access/jdbc/core.html#jdbc-JdbcClient).

### 2.13 GraphQL batching: aliases, fragments and pagination
- **Aliases** let one query ask for the same field several times with different arguments:
  ```graphql
  query ReportDetails($c0: String!, $c1: String!) {
    reportData {
      r0: report(code: $c0) { ...ReportFields }
      r1: report(code: $c1) { ...ReportFields }
    }
  }
  ```
  The response has `r0` and `r1` keys. [`GraphQlWarcraftLogsClient`](backend/src/main/java/dev/exposejae/deathtracker/wcl/GraphQlWarcraftLogsClient.java)
  builds such documents for 10 reports at a time, and for deaths `d12: table(dataType: Deaths, fightIDs: [12])`
  plus `p12: playerDetails(fightIDs: [12])` for every run of a report. 30 runs across 10 reports used to be 30
  requests, now it's at most 10, and 0 once stored.
- **Fragments** (`fragment ReportFields on Report { ... }`) avoid repeating the same selection for every alias.
- **Operation names** (`query FightDeaths`) show up in logs and let WireMock stubs match a request by what it does.
- **Pagination:** `recentReports(limit: 100, page: 2)` returns `has_more_pages`. The service pages only as far as
  needed: the asked-for number of reports, or until reports start before the season start.
- **Why aliases are built dynamically:** GraphQL variables can't make a *selection* repeat, so the document is
  generated. Only numbers and `$variables` go into it, never user input, so there's no injection risk.
- **Docs:** [GraphQL aliases and fragments](https://graphql.org/learn/queries/#aliases),
  [WCL `Report` schema](https://www.warcraftlogs.com/v2-api-docs/warcraft/report.doc.html).

### 2.14 Not blaming you for the tank: the tank-death rule
- **Rule:** when a **tank** dies, whoever they were tanking hits the group next. Any of your deaths within
  `wcl.tank-death-window` (default `20s`) **after** a tank death is flagged `afterTankDeath: { tank, time }`. The
  frontend shows it greyed out and doesn't count it, unless you tick "Count deaths after a tank death".
  If *you* are the tank, your own death never excuses itself.
- **Which players are tanks:** Warcraft Logs' own role assignment from `playerDetails(fightIDs)` (`tanks`, `healers`,
  `dps`), fetched in the same aliased query as the deaths. If it's missing, fall back to the specs in
  `friendlySpecs` (Protection, Blood, Guardian, Brewmaster, Vengeance).
- **Backend flags, frontend decides:** the API returns *every* death plus the flag, and the toggle just filters on
  the client. Changing your mind costs no request.
- `Duration` in `@ConfigurationProperties`: `tank-death-window: 20s` binds to a `java.time.Duration`. Spring
  understands `20s`, `1m`, `PT20S`.
- **Where:** `toRun` / `tankIds` / `precedingTankDeath` in
  [`DeathTrackerService`](backend/src/main/java/dev/exposejae/deathtracker/runs/DeathTrackerService.java),
  `countedDeaths` in [`lib/runs.ts`](frontend/src/lib/runs.ts).

### 2.15 Resilience: measuring *effective* effort
- **Definition used:** resilience N = every dungeon of the current season timed at +N or higher.
- **Effort for level N:** from your first timed key at +N or higher until the key that completed the set:
  - every key played in that span, timed or not, at any level;
  - time spent inside keys (the sum of run durations);
  - **distinct days played** (in your time zone, sent by the browser as an IANA id such as `Europe/Paris`), next to
    the calendar days for comparison.
  The two-week vacation example from the question: 21 calendar days, but maybe 3 days played.
- **Algorithm:** [`ResilienceCalculator`](backend/src/main/java/dev/exposejae/deathtracker/resilience/ResilienceCalculator.java)
  is a pure static function: `compute(dungeons, keys, zone, dayStartHour)`. It deduplicates keys logged by several group members
  (same dungeon and level, starting within 2 minutes), takes the best timed level per dungeon (resilience = the
  minimum of those), then walks the keys in time order for each level.
- **The season:** [`ResilienceService`](backend/src/main/java/dev/exposejae/deathtracker/resilience/ResilienceService.java)
  uses `WCL_SEASON_ZONE_ID` if set, otherwise the newest non-frozen Warcraft Logs zone named "Mythic+..."; its
  encounters are the season's dungeons. `WCL_SEASON_START` (optional) stops the scan at the season start.
- **Limits, stated in the UI:**
  - Only logged keys count.
  - Only reports whose zone is the M+ season are read; a key logged inside a raid report is missed.
  - The scan stops at `wcl.season.max-reports` (300), flagged as `truncated`.
- **Time zones:** `ZoneId.of(timeZone)` validates the parameter (an unknown id → `400`), and
  `Instant.ofEpochMilli(t).atZone(zone).toLocalDate()` gives the local day of a key.
  **Docs:** [java.time](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/time/package-summary.html).
- **A day starts at 06:00, not midnight:** a session from 22:00 to 01:30 is *one* evening of play, but two calendar
  dates. `ResilienceCalculator.day(t, zone, dayStartHour)` shifts the time back by `dayStartHour` hours before taking
  the date (`atZone(zone).minusHours(6).toLocalDate()`), so 01:30 on the 2nd belongs to "the 1st". It's a config value
  (`WCL_SEASON_DAY_START_HOUR`, default 6) sent back in the response so the UI can explain it. The same trick is used by
  games for "daily" resets.

### 2.16 Graceful degradation: stored data when Warcraft Logs says no
- **The problem:** Warcraft Logs limits API points per hour. Once they are used up every call answers `429`, and the
  app used to show only "rate limit reached" even though most of the data was already in the database.
- **`FetchContext`** ([`reports/FetchContext.java`](backend/src/main/java/dev/exposejae/deathtracker/reports/FetchContext.java))
  travels through one request and remembers how it went:
  - `live()` may call Warcraft Logs; `storedOnly()` never does (the `storedOnly=true` query parameter);
  - `attempt(() -> ...)` runs an upstream call; on a rate limit or upstream error it records the failure and returns
    nothing, so the rest of the request continues **offline** (no point hammering an API that just said no);
  - `skippedReport()` / `skippedRuns()` count what could not be loaded;
  - `notice()` turns all that into a [`DataNotice`](backend/src/main/java/dev/exposejae/deathtracker/reports/DataNotice.java)
    added to the response, and `nothingStored()` is the exception to throw when there is nothing at all to show.
- **Error detection by cause chain:** the 429 arrives wrapped in other exceptions, so `FetchContext.isRateLimited`
  walks `getCause()` looking for `HttpClientErrorException.TooManyRequests`. Business errors ("character not found")
  are *not* upstream failures and still propagate.
- **What gets stored for this:** besides reports and deaths, the last **report list** of each character and the
  season's **zones** go into a small key/value `snapshot` table (Flyway
  [`V2__snapshots.sql`](backend/src/main/resources/db/migration/V2__snapshots.sql)), as JSON written by Jackson and read
  back with a `TypeReference` (needed for generic types like `List<Zone>`, erased at runtime). H2's
  `MERGE INTO ... KEY (...)` is an "upsert".
- **Merging lists:** `ReportList.extendWith(older)` keeps the fresh list and appends stored reports it doesn't have,
  so asking for 10 reports doesn't forget the 25 stored earlier.
- **Tests:** `ApiIntegrationTest` makes WireMock answer `429` to everything (a stub with a higher priority) and checks
  that stored data is served with the notice, that the error only appears when nothing is stored, and that
  `storedOnly` never reaches WireMock. **Pattern names:** graceful degradation, [circuit breaker](https://martinfowler.com/bliki/CircuitBreaker.html) (a fuller version of the same idea).

### 2.17 Piggybacking: the API budget for (almost) free
- Warcraft Logs exposes `rateLimitData { limitPerHour pointsSpentThisHour pointsResetIn }` on the root `Query`.
  Instead of a separate request, **every** query the client sends also asks for it (one more field in the same
  GraphQL document, see `GraphQlWarcraftLogsClient`), and [`RateLimitTracker`](backend/src/main/java/dev/exposejae/deathtracker/wcl/RateLimitTracker.java)
  keeps the latest value. `pointsResetIn` (seconds) is turned into an absolute `resetsAt` so it doesn't get stale.
- [`RateLimitController`](backend/src/main/java/dev/exposejae/deathtracker/web/RateLimitController.java) serves it at
  `GET /api/rate-limit`; only if the last value is older than 5 minutes does it ask Warcraft Logs directly
  (`synchronized`, so ten browser tabs don't make ten calls). `204 No Content` means "unknown".
- This is GraphQL's strength: the client decides the shape of the answer, so extra data can ride along.

---

## 3. Frontend (React + TypeScript)

### 3.1 React mental model (vs Angular)
| Angular | React |
|---|---|
| Component class + template + decorators | A **function** that returns JSX (HTML-like syntax in TS) |
| Change detection / signals | Re-render the function when **state** or **props** change |
| `@Input()` | **props** (function parameters) |
| Services + DI | **Hooks** (`useXxx` functions) and React context |
| RxJS + HttpClient | `fetch` + **TanStack Query** for server state |
| Modules | Plain ES modules (`import`/`export`) |

- **Docs:** [react.dev: Thinking in React](https://react.dev/learn/thinking-in-react).

### 3.2 Hooks used here
- `useState`: local component state ([`App.tsx`](frontend/src/App.tsx) keeps the submitted search).
- `useEffect`: synchronize with something outside React (localStorage in
  [`useLocalStorage`](frontend/src/hooks/useLocalStorage.ts)).
- `useMemo`: cache an expensive computation between renders
  ([`KillingBlowChart`](frontend/src/components/KillingBlowChart.tsx)).
- **Custom hooks** (`useRuns`, `useLocalStorage`): plain functions whose names start with `use` and that call other
  hooks. They're React's main way of sharing logic, roughly what an Angular service would do.
- **Rules of hooks:** call them only at the top level of a component or hook, never inside `if` or loops.
- **Controlled inputs:** [`SearchForm`](frontend/src/components/SearchForm.tsx) stores every input value in state
  (`value` + `onChange`), persisted to localStorage so the last search is remembered.
- **Docs:** [Hooks reference](https://react.dev/reference/react/hooks), [Reusing logic with custom hooks](https://react.dev/learn/reusing-logic-with-custom-hooks).

### 3.3 TanStack Query (server state)
- **What:** A library for fetching, caching and syncing *server* state. You give it a `queryKey` and a `queryFn`, and
  it returns `{ data, error, isPending, isFetching, ... }`.
- **Why:** It removes the `useEffect` + `useState` + loading-flag boilerplate and adds caching per key, request
  cancellation (`signal`), retries, and "keep showing previous data while loading the next search".
- **Where:** [`useRuns`](frontend/src/hooks/useRuns.ts), `QueryClientProvider` in [`main.tsx`](frontend/src/main.tsx).
  The **React Query Devtools** (flower icon, bottom corner in dev) show every query and its cache state.
- **Docs:** [TanStack Query](https://tanstack.com/query/latest/docs/framework/react/overview).

### 3.4 Vite
- **What:** Dev server with instant start and hot module replacement, plus a production bundler (Rollup).
  Roughly what the Angular CLI does for Angular.
- **Where:** [`vite.config.ts`](frontend/vite.config.ts): React plugin, Tailwind plugin, the `@/` import alias, the dev
  proxy `/api → http://localhost:8080`, and the Vitest config.
- **Docs:** [Vite guide](https://vite.dev/guide/).

### 3.5 Tailwind CSS v4 + shadcn/ui
- **Tailwind:** utility classes (`flex gap-2 text-sm`) instead of writing CSS files. v4 is configured *in CSS*
  (`@import "tailwindcss"`, `@theme`) instead of a `tailwind.config.js`. Theme colors are CSS variables in
  [`index.css`](frontend/src/index.css), which makes dark mode a class switch (`<html class="dark">`).
- **shadcn/ui:** not an npm dependency but **copy-paste components you own**, built on Tailwind (and Radix UI for
  complex widgets). They live in [`src/components/ui/`](frontend/src/components/ui/). `components.json` lets you add
  more with `npx shadcn@latest add dialog`.
- Helper libraries: `class-variance-authority` (`cva`, typed variants such as `variant="outline"`), `clsx` +
  `tailwind-merge` (the `cn()` helper in [`lib/utils.ts`](frontend/src/lib/utils.ts)).
- **Docs:** [Tailwind CSS](https://tailwindcss.com/docs), [shadcn/ui](https://ui.shadcn.com/docs), [Radix UI](https://www.radix-ui.com/primitives).

### 3.6 TypeScript tips seen here
- `as const` + indexed access type: `REGIONS = ["us", ...] as const` and `type Region = (typeof REGIONS)[number]`
  give one source of truth for both the values and the type ([`lib/api.ts`](frontend/src/lib/api.ts)).
- Discriminated unions: after `if (query.isError)` returns, TypeScript knows `query.data` is defined.
- Generics: `useLocalStorage<SearchParams>(key, defaults)` returns a typed `[value, setValue]` tuple
  ([`useLocalStorage.ts`](frontend/src/hooks/useLocalStorage.ts)).
- Frontend interfaces mirror the backend Java records. A next step would be generating them from an OpenAPI spec.

### 3.7 Testing the frontend
- **Vitest:** Jest-compatible test runner that reuses the Vite config.
- **React Testing Library:** test what the user sees (`getByRole`, `getByLabelText`), not implementation details.
  `user-event` simulates real typing and clicking.
- **Where:** [`RunsTable.test.tsx`](frontend/src/components/RunsTable.test.tsx) (expand/collapse, pagination),
  [`RunsResults.test.tsx`](frontend/src/components/RunsResults.test.tsx) (filter drives the summary, chart and table),
  [`RunsResults.tankDeaths.test.tsx`](frontend/src/components/RunsResults.tankDeaths.test.tsx) (the toggle changes
  counts, chart and the "not counted" marker),
  [`ResilienceView.test.tsx`](frontend/src/components/ResilienceView.test.tsx) (renders a fake API response),
  [`SearchForm.test.tsx`](frontend/src/components/SearchForm.test.tsx),
  [`KillingBlowChart.test.ts`](frontend/src/components/KillingBlowChart.test.ts) (pure function, no rendering needed).
- A small test-data factory, `makeRun(overrides)` in [`test/fixtures.ts`](frontend/src/test/fixtures.ts), keeps tests
  short: each test only spells out the fields it cares about. It's like a test builder in Java.
- `within(element)` scopes queries to part of the page, e.g. the filter group or a table row.
- **Docs:** [Vitest](https://vitest.dev/guide/), [Testing Library](https://testing-library.com/docs/react-testing-library/intro/).

### 3.8 Compact runs table, pagination and filtering
The first version rendered one big card per run. With 50+ runs that became an endless scroll. Now the runs are in a
dense **table with expandable rows**, **paginated** 10 per page, with an **All / Completed / Not completed** filter.
- **Lifting state up:** the filter state lives in [`RunsResults`](frontend/src/components/RunsResults.tsx), the closest
  common parent of everything that depends on it. It passes the filtered runs down to the summary tiles, the chart
  and [`RunsTable`](frontend/src/components/RunsTable.tsx), so they always agree. This is React's alternative to a
  shared Angular service.
  **Docs:** [Sharing state between components](https://react.dev/learn/sharing-state-between-components).
- **Resetting state with `key`:** when the filter or the character changes, the table should go back to page 1 and
  collapse every row. Instead of a `useEffect` that resets state, `RunsResults` renders `<RunsTable key={...filter} />`.
  A new key makes React throw away the old component instance and mount a fresh one.
  **Docs:** [Resetting state with a key](https://react.dev/learn/preserving-and-resetting-state#option-2-resetting-state-with-a-key).
- **Derive, don't sync:** the current page is clamped while rendering (`Math.min(page, pageCount - 1)`) and the visible
  rows are `runs.slice(...)`. Nothing is copied into extra state that could go stale.
  **Docs:** [You might not need an effect](https://react.dev/learn/you-might-not-need-an-effect).
- **`useMemo` for referential stability:** `filteredRuns` is memoized, so children that memoize on it (the chart)
  don't recompute when an unrelated state changes.
- **Immutable state updates:** expanded rows are a `Set`. `toggle` copies it (`new Set(previous)`) before changing
  it, because React only re-renders when it gets a *new* object.
- **`<Fragment key>`:** each run renders two `<tr>` (the row and its details), wrapped in a keyed `Fragment` because
  `<>` can't take a key.
- **Filter as a typed union:** `STATUS_FILTERS = ["all", "completed", "incomplete"] as const` in
  [`lib/runs.ts`](frontend/src/lib/runs.ts) is the single source of both the buttons and the `StatusFilter` type. The
  `switch` on `RunStatus` in [`RunStatusBadge`](frontend/src/components/RunStatusBadge.tsx) is exhaustive, so
  TypeScript complains if a new status is added and not handled.
- **Accessibility:**
  - The expand button uses `aria-expanded` + `aria-controls`.
  - The segmented filter is a `role="group"` of buttons with `aria-pressed`.
  - Pagination is a `<nav aria-label="Pagination">`.
  - Tests query those roles and names (`getByRole("button", { name: /show deaths/i })`), so the tests also check the a11y.
  - **Docs:** [MDN: aria-expanded](https://developer.mozilla.org/en-US/docs/Web/Accessibility/ARIA/Attributes/aria-expanded).
- **Responsive table:**
  - Less important columns are hidden on small screens (`hidden md:table-cell`).
  - Badges show only their icon below `sm`, with the label kept for screen readers (`sr-only sm:not-sr-only`).
  - The wrapper has `overflow-x-auto` as a safety net.
- **Client-side vs server-side filtering:** the backend already returns every run, so filtering in the browser is
  instant and costs no extra API points. With thousands of rows you would filter and paginate on the server, or
  virtualize the list with [TanStack Virtual](https://tanstack.com/virtual) or [TanStack Table](https://tanstack.com/table).

### 3.9 Tabs, a toggle, and queries that only run when needed
- **Accessible tabs without a library:** [`components/ui/tabs.tsx`](frontend/src/components/ui/tabs.tsx) follows the
  [WAI-ARIA tabs pattern](https://www.w3.org/WAI/ARIA/apg/patterns/tabs/):
  - `role="tablist"` / `role="tab"` / `role="tabpanel"`, linked with `aria-controls` / `aria-labelledby`;
  - `aria-selected` on the active tab;
  - a *roving tabIndex* (only the active tab is in the Tab order) and arrow / Home / End keys to move between tabs.
  It's a **generic component** (`Tabs<T extends string>`), so `onChange` receives the exact union type
  (`"deaths" | "resilience"`). [Radix Tabs](https://www.radix-ui.com/primitives/docs/components/tabs) (what
  shadcn/ui uses) would do the same. Writing it once shows what those libraries do for you.
- **Native checkbox as a toggle:** [`TankDeathToggle`](frontend/src/components/TankDeathToggle.tsx) is a real
  `<input type="checkbox">` inside a `<label>`: keyboard, screen readers and "click the text" all work for free.
  Tailwind's `has-focus-visible:` variant puts the focus ring on the label.
- **Derived data instead of mutated data:** `withCountedDeaths(runs, include)` in [`lib/runs.ts`](frontend/src/lib/runs.ts)
  returns copies of the runs with the excused deaths removed. The summary and chart get those copies, while the table
  still gets the full runs so it can show the greyed deaths.
- **Lazy queries with `enabled`:** `useRuns(params, tab === "deaths")` and `useResilience(params, tab === "resilience")`
  in [`App.tsx`](frontend/src/App.tsx). A query with `enabled: false` doesn't fetch, but keeps its cached data. So the
  expensive season scan only runs when you open the Resilience tab, and switching tabs back and forth is instant.
- **Query keys only hold what matters:** the resilience key is `["resilience", {name, realm, region}, timeZone]`.
  Changing "Min key" or "Reports" doesn't refetch it, because those don't affect resilience.
- **Render props:** `QueryState` in `App.tsx` takes `children: (data) => ReactNode`, so loading and error handling is
  written once for both tabs and the child only renders when `data` is there (with the right type).
- **`Intl`:** `Intl.DateTimeFormat().resolvedOptions().timeZone` gives the browser's IANA time zone, sent to the
  backend so "days played" uses your clock and not the server's.

### 3.10 Stale-while-revalidate, recent players and the budget indicator
- **Stale-while-revalidate (SWR):** show what you have *now*, refresh in the background, swap in the new data.
  [`useStoredThenLive`](frontend/src/hooks/useStoredThenLive.ts) does it with **two queries**:
  1. `[...key, "stored"]` calls the API with `storedOnly=true`: the backend answers from its database in milliseconds;
  2. `key` is the live request, which may take seconds (new reports to download) or fail (rate limit).
  It returns `data = live ?? stored`, `isRefreshing` (data shown, live request running) and `refreshError` (live failed
  but stored data is shown), and only reports an error when there is nothing to show. `useRuns` and `useResilience`
  are now thin wrappers around it. TanStack Query's own `staleTime` is SWR *within* the browser; this extends it to the
  server's database. **Docs:** [RFC 5861](https://www.rfc-editor.org/rfc/rfc5861), [TanStack Query caching](https://tanstack.com/query/latest/docs/framework/react/guides/caching).
- **`isPlaceholderData`:** with `keepPreviousData`, a new query key first shows the *previous* key's data. Useful
  when only a filter changed, but it must not pass for the new character's data (see the comment in the hook).
- **"New" runs without reloading:** [`useNewRuns`](frontend/src/hooks/useNewRuns.ts) remembers, in a `useRef`, the
  newest run start it has shown for the current search. When the live answer arrives, runs newer than that are
  highlighted in [`RunsTable`](frontend/src/components/RunsTable.tsx) and counted in a "N new" badge. React's
  reconciliation (the `key` of each row) keeps the existing rows, and the table's page/expanded state, as they are:
  only the new rows are inserted, at the top because runs are sorted newest first.
  - `useRef` vs `useState`: a ref holds a value across renders **without** causing a re-render when it changes.
- **Graceful degradation in the UI:** [`DataStatus`](frontend/src/components/DataStatus.tsx) shows "checking Warcraft
  Logs…" while refreshing, or an amber notice (with `role="status"` for screen readers) when the data is stored-only
  because of a rate limit.
- **Lifting state up:** the search form's values moved from `SearchForm` to `App`, so the
  [`RecentPlayers`](frontend/src/components/RecentPlayers.tsx) chips can fill the form and start a search. This is the
  React answer to "two siblings need the same state": it lives in their closest common parent, passed down as props.
- **`localStorage`:** recent players and the last search survive reloads via
  [`useLocalStorage`](frontend/src/hooks/useLocalStorage.ts) (now also for arrays). A character is added only once
  something was found for it, so typos don't pollute the list. Pure helpers (`addRecentPlayer`: dedupe, most recent
  first, at most 8) are easy to unit test. **Docs:** [MDN Web Storage](https://developer.mozilla.org/en-US/docs/Web/API/Web_Storage_API).
- **Budget indicator:** [`ApiBudget`](frontend/src/components/ApiBudget.tsx) polls `/api/rate-limit` with
  `refetchInterval` (5 min), and `App` calls `queryClient.invalidateQueries(["rateLimit"])` when a live request ends,
  since it just updated the numbers. The countdown is a tiny `useNow` hook: `setInterval` in a `useEffect` whose
  cleanup clears it (otherwise timers leak when the component unmounts).
- **Testing hooks:** `renderHook` with a `QueryClientProvider` wrapper and a hand-made "deferred" promise lets
  [`useStoredThenLive.test.tsx`](frontend/src/hooks/useStoredThenLive.test.tsx) check the in-between state (stored data
  shown, live still loading) before resolving the live answer.

---

## 4. Docker and Docker Compose
- **Multi-stage builds:** a build stage (Maven/Node with all tooling) produces the artifact, and a small runtime stage
  (JRE / nginx) ships only what's needed. See [`backend/Dockerfile`](backend/Dockerfile) and
  [`frontend/Dockerfile`](frontend/Dockerfile).
- **Layer caching:** copy `pom.xml` / `package.json` and download dependencies *before* copying sources, so code
  changes don't re-download the internet.
- **nginx as reverse proxy:** [`frontend/nginx.conf`](frontend/nginx.conf) serves the SPA and forwards `/api/` to the
  `backend` service. Compose's internal DNS resolves service names.
- [`docker-compose.yml`](docker-compose.yml) wires both services and injects the credentials from `.env`.
- **Named volumes:** `backend-data:/data` keeps the H2 database file outside the container, so
  `docker compose up --build` (a brand-new container) still has every report fetched before.
  `docker compose down -v` deletes the volume, which is how you reset the cache.
- **Docs:** [Multi-stage builds](https://docs.docker.com/build/building/multi-stage/), [Compose file reference](https://docs.docker.com/reference/compose-file/),
  [Volumes](https://docs.docker.com/engine/storage/volumes/).

---

## 5. Git worktrees (how the agent worked next to you)
- **What:** one repository (one `.git` folder, one set of commits and branches) with **several working folders**,
  each with a different branch checked out. `git worktree add ../other-folder some-branch` creates one.
- **Here:** your clone is the main worktree. The Copilot agent worked in a second worktree under
  `copilot-worktrees/...` on its own branch. Both share the same `.git`, so a commit made in the agent's folder is
  immediately visible from yours (`git log agent-branch`, `git merge agent-branch`) without any push or fetch.
- **Rules:**
  - A branch can be checked out in only one worktree at a time (Git refuses a second one).
  - `git worktree list` shows them all.
  - `git worktree remove <path>` deletes one, and `git worktree prune` cleans up entries whose folder is gone.
  - Untracked files (`.env`, `node_modules`, `data/`) are per folder: each worktree needs its own.
- **Why it's handy:** review or run a feature branch without stashing your own work, or run a long test suite on
  one branch while coding on another.
- **Docs:** [git-worktree](https://git-scm.com/docs/git-worktree).

---

## 6. Next steps / ideas to learn more
- **Deduplicate runs:** the same key can show up in several reports when more than one player logged it (the
  resilience calculator already does this; the deaths tab doesn't yet).
- **Smarter tank rule:** also excuse deaths after a *healer* death, or weight them; make the window a UI setting.
- **Resilience chart:** plot keys played per level, or progress over the season, e.g. with [Recharts](https://recharts.org/).
- **Background refresh:** a `@Scheduled` job that pre-fetches the season for recently searched characters, so the
  Resilience tab is instant. Or push new runs to the browser with Server-Sent Events instead of refetching.
- **PostgreSQL + Testcontainers:** swap H2 for Postgres in Compose and run the integration test against a real
  Postgres with [Testcontainers](https://java.testcontainers.org/).
- **Sortable columns:** sort the runs table by key level, deaths or date, e.g. with [TanStack Table](https://tanstack.com/table).
- **Shareable URLs:** put the search, the filter and the page in the URL (`?name=...`) with [TanStack Router](https://tanstack.com/router) or React Router.
- **More data:** show avoidable damage taken, interrupts, or deaths per dungeon/affix (more GraphQL `table` data types).
- **Rate-limit awareness:** cap concurrent calls with a `Semaphore`, or skip expensive refreshes automatically when
  the point budget (already shown in the UI) is almost used up.
- **Fault tolerance:** retries with backoff via [Spring Retry](https://github.com/spring-projects/spring-retry) or
  [Resilience4j](https://resilience4j.readme.io/).
- **Type-safe GraphQL:** generate Java types from the Warcraft Logs schema (e.g. with DGS codegen).
- **OpenAPI:** add `springdoc-openapi` and generate the frontend TypeScript client from it.
- **Distributed cache:** swap Caffeine for Redis (`spring-boot-starter-data-redis`) and see how `@Cacheable` stays the same.
- **CI:** a GitHub Actions workflow that runs `./mvnw verify` and `npm test` on every push.
- **Testcontainers:** run the app's Docker image in an end-to-end test, or try Playwright for browser tests.
- **GraalVM native image:** `./mvnw -Pnative native:compile` for millisecond startup.
- **React Server Components / Next.js:** compare the SPA approach with server rendering.
