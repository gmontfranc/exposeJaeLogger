export const REGIONS = ["us", "eu", "kr", "tw", "cn"] as const
export type Region = (typeof REGIONS)[number]

export interface SearchParams {
  name: string
  realm: string
  region: Region
  minKeyLevel: number
  limit: number
}

// These interfaces mirror the Java records in backend/.../runs/RunsResponse.java.
export interface Death {
  time: string
  offsetMs: number
  killingBlow: string
  abilityId: number | null
  /** Set when a tank died shortly before: such deaths are usually not the player's fault. */
  afterTankDeath: TankDeath | null
}

export interface TankDeath {
  tank: string
  /** "m:ss" into the run. */
  time: string
}

export type RunStatus = "TIMED" | "DEPLETED" | "INCOMPLETE"

export interface Run {
  reportCode: string
  fightId: number
  dungeon: string
  keyLevel: number
  startedAt: number | null
  durationMs: number | null
  /** TIMED/DEPLETED = key completed (in time / over time), INCOMPLETE = abandoned or not finished. */
  status: RunStatus
  /** Keystone upgrade levels (1-3) when timed, otherwise 0. */
  upgrades: number
  url: string
  deaths: Death[]
}

export interface RunsResponse {
  character: string
  realm: string
  region: Region
  minKeyLevel: number
  /** Deaths this soon after a tank death are flagged with afterTankDeath. */
  tankDeathWindowMs: number
  runs: Run[]
  /** Set when (part of) the data comes from the backend's storage only, see DataNotice. */
  notice: DataNotice | null
}

// Mirrors backend/.../reports/DataNotice.java.
export interface DataNotice {
  /** RATE_LIMITED / UPSTREAM_ERROR: Warcraft Logs failed, stored data shown. STORED_ONLY: not checked yet. */
  reason: "RATE_LIMITED" | "UPSTREAM_ERROR" | "STORED_ONLY"
  message: string
  /** Reports that could not be loaded at all (never stored). */
  skippedReports: number
  /** Runs left out because their deaths were never stored. */
  skippedRuns: number
}

/** Options shared by the character endpoints. */
export interface FetchOptions {
  /** Answer from the backend's database only, without calling Warcraft Logs (fast, used for the first paint). */
  storedOnly?: boolean
  signal?: AbortSignal
}

export class ApiError extends Error {
  readonly status: number

  constructor(message: string, status: number) {
    super(message)
    this.name = "ApiError"
    this.status = status
  }
}

/** "Tarren Mill" -> "tarren-mill", "Kel'Thuzad" -> "kelthuzad" (Warcraft Logs server slugs). */
export function toRealmSlug(realm: string): string {
  return realm
    .trim()
    .toLowerCase()
    .replace(/['’]/g, "")
    .replace(/\s+/g, "-")
}

export type CharacterParams = Pick<SearchParams, "name" | "realm" | "region">

function characterPath(params: CharacterParams): string {
  return [params.region, toRealmSlug(params.realm), params.name.trim()].map(encodeURIComponent).join("/")
}

export async function fetchRuns(params: SearchParams, options: FetchOptions = {}): Promise<RunsResponse> {
  const query = new URLSearchParams({
    minKeyLevel: String(params.minKeyLevel),
    limit: String(params.limit),
  })
  if (options.storedOnly) query.set("storedOnly", "true")
  return getJson<RunsResponse>(`/api/characters/${characterPath(params)}/runs?${query}`, options.signal)
}

/** @param timeZone IANA zone used to count "days played", e.g. "Europe/Paris". */
export async function fetchResilience(
  params: CharacterParams,
  timeZone: string,
  options: FetchOptions = {},
): Promise<ResilienceResponse> {
  const query = new URLSearchParams({ timeZone })
  if (options.storedOnly) query.set("storedOnly", "true")
  return getJson<ResilienceResponse>(`/api/characters/${characterPath(params)}/resilience?${query}`, options.signal)
}

// Mirrors backend/.../wcl/RateLimitTracker.RateLimit.
export interface RateLimit {
  limitPerHour: number
  pointsSpentThisHour: number
  /** Epoch millis when the hourly budget resets. */
  resetsAt: number
  /** Epoch millis when Warcraft Logs reported these numbers. */
  observedAt: number
}

/** The Warcraft Logs point budget, or null when the backend doesn't know it (HTTP 204). */
export async function fetchRateLimit(signal?: AbortSignal): Promise<RateLimit | null> {
  const response = await fetch("/api/rate-limit", { signal, headers: { Accept: "application/json" } })
  if (response.status === 204 || !response.ok) return null
  return (await response.json()) as RateLimit
}

async function getJson<T>(url: string, signal?: AbortSignal): Promise<T> {
  const response = await fetch(url, {
    signal,
    headers: { Accept: "application/json" },
  })

  if (!response.ok) {
    // The backend answers errors with RFC 9457 problem details: { title, detail, status }.
    let message = `Request failed (${response.status})`
    try {
      const problem = (await response.json()) as { title?: string; detail?: string }
      message = problem.detail ?? problem.title ?? message
    } catch {
      // body was not JSON, keep the generic message
    }
    throw new ApiError(message, response.status)
  }

  return (await response.json()) as T
}

// Mirrors backend/.../resilience/ResilienceResponse.java.
export interface ResilienceDungeon {
  encounterId: number
  name: string
  /** Highest key timed in this dungeon, null if never timed. */
  bestTimedLevel: number | null
}

export interface ResilienceLevel {
  level: number
  /** Epoch millis of the first timed key at this level or higher. */
  startedAt: number
  /** Epoch millis when the key that completed the set ended. */
  reachedAt: number
  completedWith: string | null
  keysPlayed: number
  timedKeys: number
  timeInKeysMs: number
  daysPlayed: number
  calendarDays: number
}

export interface ResilienceResponse {
  character: string
  realm: string
  region: Region
  season: { zoneId: number; name: string }
  timeZone: string
  /** Hour (user time) at which a new day starts for daysPlayed/calendarDays, e.g. 6 = 06:00. */
  dayStartHour: number
  /** Every dungeon timed at this level or higher; null while a dungeon was never timed. */
  resilience: number | null
  dungeons: ResilienceDungeon[]
  levels: ResilienceLevel[]
  nextLevel: { level: number; missing: ResilienceDungeon[] } | null
  reportsScanned: number
  keysCounted: number
  /** The report limit was hit before the start of the season. */
  truncated: boolean
  notice: DataNotice | null
}