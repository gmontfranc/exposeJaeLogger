import type { Death, Run } from "@/lib/api"

export const STATUS_FILTERS = ["all", "completed", "incomplete"] as const
export type StatusFilter = (typeof STATUS_FILTERS)[number]

export function isCompleted(run: Run): boolean {
  return run.status !== "INCOMPLETE"
}

export function filterRuns(runs: Run[], filter: StatusFilter): Run[] {
  switch (filter) {
    case "all":
      return runs
    case "completed":
      return runs.filter(isCompleted)
    case "incomplete":
      return runs.filter((run) => !isCompleted(run))
  }
}

/** Deaths that count against the player: those right after a tank death are left out unless asked for. */
export function countedDeaths(run: Run, includeTankDeaths: boolean): Death[] {
  return includeTankDeaths ? run.deaths : run.deaths.filter((death) => death.afterTankDeath === null)
}

/** The same runs, with only their counted deaths: what the summary tiles and the chart are computed from. */
export function withCountedDeaths(runs: Run[], includeTankDeaths: boolean): Run[] {
  return includeTankDeaths ? runs : runs.map((run) => ({ ...run, deaths: countedDeaths(run, false) }))
}

export function runKey(run: Run): string {
  return `${run.reportCode}-${run.fightId}`
}
