import { useMemo, useState } from "react"
import { KillingBlowChart } from "@/components/KillingBlowChart"
import { RunsSummary } from "@/components/RunsSummary"
import { RunsTable } from "@/components/RunsTable"
import { StatusFilter } from "@/components/StatusFilter"
import type { RunsResponse } from "@/lib/api"
import { filterRuns, type StatusFilter as Filter } from "@/lib/runs"

/** Filter state lives here so the summary tiles, the chart and the table all show the same runs. */
export function RunsResults({ data }: { data: RunsResponse }) {
  const [filter, setFilter] = useState<Filter>("all")
  // Memoized so the array identity is stable between renders (KillingBlowChart's useMemo depends on it).
  const filteredRuns = useMemo(() => filterRuns(data.runs, filter), [data.runs, filter])

  return (
    <div className="grid gap-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 className="text-lg font-semibold">Runs</h2>
        <StatusFilter runs={data.runs} value={filter} onChange={setFilter} />
      </div>
      <RunsSummary runs={filteredRuns} />
      <KillingBlowChart runs={filteredRuns} />
      {/* Changing `key` remounts the table, which resets its page and expanded rows. */}
      <RunsTable key={`${data.character}-${data.realm}-${data.region}-${filter}`} runs={filteredRuns} />
    </div>
  )
}
