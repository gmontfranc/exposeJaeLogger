import type { Run } from "@/lib/api"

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

export function runKey(run: Run): string {
  return `${run.reportCode}-${run.fightId}`
}
