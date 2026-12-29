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
  runs: Run[]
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

export async function fetchRuns(params: SearchParams, signal?: AbortSignal): Promise<RunsResponse> {
  const path = [params.region, toRealmSlug(params.realm), params.name.trim()].map(encodeURIComponent).join("/")
  const query = new URLSearchParams({
    minKeyLevel: String(params.minKeyLevel),
    limit: String(params.limit),
  })

  const response = await fetch(`/api/characters/${path}/runs?${query}`, {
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

  return (await response.json()) as RunsResponse
}
