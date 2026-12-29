# Learning notes

This project is a playground. Each section explains **what** a concept is, **why** it's used here, **where** to find
it in the repo, and links to the official docs. Sections build on Java/Spring/Angular knowledge, with comparisons
where they help.

---

## 1. Architecture at a glance

```mermaid
flowchart LR
  Browser["React SPA<br/>(Vite dev server or nginx)"] -- "GET /api/characters/..." --> API["Spring Boot<br/>RunsController"]
  API --> Service["DeathTrackerService"]
  Service --> Client["GraphQlWarcraftLogsClient<br/>(@Cacheable)"]
  Client -- "client_credentials" --> Token["warcraftlogs.com/oauth/token"]
  Client -- "GraphQL POST + Bearer token" --> WCL["warcraftlogs.com/api/v2/client"]
```

- The browser only ever talks to **our** backend (same origin through a proxy, so no CORS and no secrets in the browser).
- The backend holds the Warcraft Logs credentials and translates two GraphQL queries into one simple REST response.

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

### 2.4 Caching with Caffeine (`@Cacheable`)
- **What:** Spring's cache abstraction: annotate a method with `@Cacheable("name")` and Spring stores the return value
  under a key built from the arguments. Caffeine is a high-performance in-memory cache implementation.
- **Why:** Warcraft Logs rate-limits clients by *points per hour*. Uploaded fights never change, so death tables are
  cached for 24h. Recent reports change as the player keeps playing, so they're cached for 5 minutes.
- **Where:** [`CacheConfig`](backend/src/main/java/dev/exposejae/deathtracker/config/CacheConfig.java) (one TTL per
  cache via `registerCustomCache`), `@Cacheable` in `GraphQlWarcraftLogsClient`, `@EnableCaching` in
  [`DeathTrackerApplication`](backend/src/main/java/dev/exposejae/deathtracker/DeathTrackerApplication.java).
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
  - [`DeathTrackerService.fetchDeathsInParallel`](backend/src/main/java/dev/exposejae/deathtracker/runs/DeathTrackerService.java)
    fetches the deaths table of every run concurrently with `Executors.newVirtualThreadPerTaskExecutor()`.
    Try-with-resources on an `ExecutorService` (Java 19+) waits for every task before closing.
- **Trade-off:** parallel calls finish faster but spend the API rate-limit budget faster too. Caching softens that.
  A `Semaphore` would be the next step to cap concurrency.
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
- **Unit test, no Spring:** [`DeathTrackerServiceTest`](backend/src/test/java/dev/exposejae/deathtracker/runs/DeathTrackerServiceTest.java)
  uses a hand-written fake `WarcraftLogsClient`. It's fast, readable, and covers the ported Python logic (filtering,
  realm matching, `m:ss` formatting). `@ParameterizedTest` + `@CsvSource` cover many inputs in a few lines.
- **Full-stack test with WireMock:** [`RunsApiIntegrationTest`](backend/src/test/java/dev/exposejae/deathtracker/runs/RunsApiIntegrationTest.java)
  boots the whole app (`@SpringBootTest` + `MockMvc`) and points both the token URL and the GraphQL URL at a local
  WireMock server (`@DynamicPropertySource`). It checks the real OAuth2 flow (Bearer header), JSON mapping,
  caching (`wireMock.verify(1, ...)`), 404 and 400 handling, with no real credentials needed.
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
- **Docs:** [Multi-stage builds](https://docs.docker.com/build/building/multi-stage/), [Compose file reference](https://docs.docker.com/reference/compose-file/).

---

## 5. Next steps / ideas to learn more
- **Deduplicate runs:** the same key can show up in several reports when more than one player logged it.
- **Sortable columns:** sort the runs table by key level, deaths or date, e.g. with [TanStack Table](https://tanstack.com/table).
- **Shareable URLs:** put the search, the filter and the page in the URL (`?name=...`) with [TanStack Router](https://tanstack.com/router) or React Router.
- **More data:** show avoidable damage taken, interrupts, or deaths per dungeon/affix (more GraphQL `table` data types).
- **Rate-limit awareness:** query `rateLimitData { pointsSpentThisHour limitPerHour }` and expose it in the UI.
  Cap concurrent calls with a `Semaphore`.
- **Resilience:** retries with backoff via [Spring Retry](https://github.com/spring-projects/spring-retry) or
  [Resilience4j](https://resilience4j.readme.io/).
- **Type-safe GraphQL:** generate Java types from the Warcraft Logs schema (e.g. with DGS codegen).
- **OpenAPI:** add `springdoc-openapi` and generate the frontend TypeScript client from it.
- **Distributed cache:** swap Caffeine for Redis (`spring-boot-starter-data-redis`) and see how `@Cacheable` stays the same.
- **CI:** a GitHub Actions workflow that runs `./mvnw verify` and `npm test` on every push.
- **Testcontainers:** run the app's Docker image in an end-to-end test, or try Playwright for browser tests.
- **GraalVM native image:** `./mvnw -Pnative native:compile` for millisecond startup.
- **React Server Components / Next.js:** compare the SPA approach with server rendering.
