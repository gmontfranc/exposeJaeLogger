# exposeJaeLogger

Warcraft Logs Mythic+ death tracker: enter a character and see **where and how they died** in their recent
Mythic+ keys, with a link to every log and a chart of the most frequent killing blows. Runs are shown in a compact,
paginated table (click a row to see its deaths). You can filter them by **completed** vs **not completed**, and each
run shows a Timed / Depleted / Not completed badge.

- **Tank deaths:** if a tank died, your deaths in the next 20 seconds are greyed out and not counted (toggle
  "Count deaths after a tank death" to include them).
- **Resilience tab:** your current resilience level (every season dungeon timed at +N or higher) and the *effective*
  effort each level took: keys played, time spent in keys and days actually played (not just calendar days).
  Only keys logged on Warcraft Logs are counted.

- **Backend:** Spring Boot 3 / Java 21. Calls the [Warcraft Logs v2 GraphQL API](https://www.warcraftlogs.com/v2-api-docs/warcraft/)
  with OAuth2 client credentials, caches report lists in memory (Caffeine) and stores fetched reports in an embedded
  H2 database (Flyway migrations).
- **Frontend:** React + TypeScript + Vite, Tailwind CSS v4, shadcn/ui-style components, TanStack Query.

> 📚 This is a learning project. See **[LEARNING.md](LEARNING.md)** for the concepts used, why, and where to find them in the code.

## Prerequisites

| Tool | Version | Needed for |
|---|---|---|
| JDK | 21+ | backend (local) |
| Node.js | 20+ (22 recommended) | frontend (local) |
| Docker + Docker Compose | recent | running everything in containers |

You also need a **Warcraft Logs API client**: go to <https://www.warcraftlogs.com/api/clients/>, create a client
(any name, no redirect URL needed), and copy its **client ID** and **client secret**.

## Configure credentials (never commit them!)

```bash
cp .env.example .env        # Windows: copy .env.example .env
# then edit .env and fill in WCL_CLIENT_ID and WCL_CLIENT_SECRET
```

`.env` is git-ignored. The backend reads `WCL_CLIENT_ID` / `WCL_CLIENT_SECRET` from environment variables, or from
`.env` in the repo root / `backend/` folder when run locally. Docker Compose reads the same `.env` file.
Without credentials the backend refuses to start (`Client id must not be empty`).

Optional settings (also in `.env`):

| Variable | Default | Description |
|---|---|---|
| `WCL_SEASON_ZONE_ID` | auto | Warcraft Logs zone id of the current M+ season. Empty = the newest "Mythic+" zone. |
| `WCL_SEASON_START` | none | First day of the season (`yyyy-MM-dd`). Older reports are not scanned. |
| `WCL_SEASON_DAY_START_HOUR` | `6` | Hour (user time) at which a new day starts for "days played", so a session past midnight counts as one day. |

## How data is cached

- The character's **report list** is kept in memory for 5 minutes. A smaller "Reports" value reuses the cached list.
- **Report details and deaths** are stored in an embedded H2 database (`backend/data/` when run locally, the `backend-data`
  volume in Docker) and survive restarts. A report is only re-downloaded if it changed (a live log that grew).
- Missing reports are fetched 10 per request, in parallel, and deaths with one request per report.
- The last report list of each character and the season's dungeon list are stored too, so the app keeps working
  when Warcraft Logs is down or the **rate limit** is reached: you get the stored data with a notice saying it may be
  incomplete. An error is only shown when nothing is stored.
- The UI first asks for stored data only (`storedOnly=true`, instant), then for the live data, and highlights runs
  that the refresh found. Recently searched characters are kept in the browser (`localStorage`).
- Every query also asks Warcraft Logs for its `rateLimitData` (points used this hour), shown at the top of the page.
- To reset: delete `backend/data/` (local) or run `docker compose down -v`.

## Run with Docker Compose

```bash
docker compose up --build
```

Open <http://localhost:3000>. The API is also reachable directly at <http://localhost:8080>.

## Run locally (for development)

Backend (port 8080):

```bash
cd backend
./mvnw spring-boot:run        # Windows: mvnw.cmd spring-boot:run
```

Frontend (port 5173, proxies `/api` to the backend):

```bash
cd frontend
npm install
npm run dev
```

Open <http://localhost:5173>.

## Tests

```bash
cd backend && ./mvnw test     # unit tests + full-stack test against a WireMock-faked Warcraft Logs
cd frontend && npm test       # Vitest + React Testing Library
```

## API

`GET /api/characters/{region}/{realm}/{name}/runs?minKeyLevel=10&limit=10`

| Parameter | Description |
|---|---|
| `region` | `us`, `eu`, `kr`, `tw` or `cn` |
| `realm` | realm slug, e.g. `tarren-mill` |
| `name` | character name |
| `minKeyLevel` | lowest keystone level to include (2-40, default 10) |
| `limit` | number of recent reports to scan (1-25, default 10) |
| `storedOnly` | `true` = answer from stored data only, never call Warcraft Logs (`404` if nothing is stored) |

Errors are returned as [RFC 9457 problem details](https://www.rfc-editor.org/rfc/rfc9457) (`404` unknown character,
`400` invalid input, `429` rate limited, `502` Warcraft Logs error).

Each death has `afterTankDeath: { tank, time }` (or `null`) and the response has `tankDeathWindowMs`.
When (part of) the answer comes from stored data, `notice` says why (`RATE_LIMITED`, `UPSTREAM_ERROR` or
`STORED_ONLY`) and how many reports/runs could not be loaded; otherwise it is `null`.

`GET /api/characters/{region}/{realm}/{name}/resilience?timeZone=Europe/Paris`

Scans the character's reports of the current season (paginated, up to 300) and returns the resilience level, the
best timed key per dungeon, the effort per level and the dungeons missing for the next level. `timeZone` (IANA id,
default `UTC`) and `dayStartHour` in the response decide what counts as a "day played". It also accepts `storedOnly`
and returns a `notice`.

`GET /api/rate-limit` returns `{ limitPerHour, pointsSpentThisHour, resetsAt, observedAt }` (epoch millis), or `204`
when unknown. The value is learned from regular queries; Warcraft Logs is only asked directly when it is older than
5 minutes.

Operational endpoints: `/actuator/health`, `/actuator/caches`, `/actuator/metrics/cache.gets`.

## Project layout

```
backend/    Spring Boot app (config/, wcl/ = Warcraft Logs client, reports/ = cache + DB + batching,
            runs/ = deaths endpoint, resilience/ = resilience endpoint, web/ = error handling,
            resources/db/migration/ = Flyway SQL)
frontend/   React app (components/, components/ui/ = shadcn-style primitives, hooks/, lib/)
docker-compose.yml
LEARNING.md
```

