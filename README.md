# exposeJaeLogger

Warcraft Logs Mythic+ death tracker: enter a character and see **where and how they died** in their recent
Mythic+ keys, with a link to every log and a chart of the most frequent killing blows. Runs are shown in a compact,
paginated table (click a row to see its deaths). You can filter them by **completed** vs **not completed**, and each
run shows a Timed / Depleted / Not completed badge.

- **Backend:** Spring Boot 3 / Java 21. Calls the [Warcraft Logs v2 GraphQL API](https://www.warcraftlogs.com/v2-api-docs/warcraft/)
  with OAuth2 client credentials and caches results with Caffeine.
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

Errors are returned as [RFC 9457 problem details](https://www.rfc-editor.org/rfc/rfc9457) (`404` unknown character,
`400` invalid input, `429` rate limited, `502` Warcraft Logs error).

Operational endpoints: `/actuator/health`, `/actuator/caches`, `/actuator/metrics/cache.gets`.

## Project layout

```
backend/    Spring Boot app (config/, wcl/ = Warcraft Logs client, runs/ = service + REST controller, web/ = error handling)
frontend/   React app (components/, components/ui/ = shadcn-style primitives, hooks/, lib/)
docker-compose.yml
LEARNING.md
```

