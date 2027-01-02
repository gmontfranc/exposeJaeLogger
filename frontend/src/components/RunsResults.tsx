import { useMemo, useState } from "react"
import { Sparkles } from "lucide-react"
import { KillingBlowChart } from "@/components/KillingBlowChart"
import { RunsSummary } from "@/components/RunsSummary"
import { RunsTable } from "@/components/RunsTable"
import { StatusFilter } from "@/components/StatusFilter"
import { TankDeathToggle } from "@/components/TankDeathToggle"
import type { RunsResponse } from "@/lib/api"
import { filterRuns, withCountedDeaths, type StatusFilter as Filter } from "@/lib/runs"

/** Filter state lives here so the summary tiles, the chart and the table all show the same runs. */
export function RunsResults({
  data,
  newRunKeys = new Set(),
}: {
  data: RunsResponse
  /** Runs that arrived with the background refresh, highlighted in the table. */
  newRunKeys?: ReadonlySet<string>
}) {
  const [filter, setFilter] = useState<Filter>("all")
  const [includeTankDeaths, setIncludeTankDeaths] = useState(false)
  // Memoized so the array identity is stable between renders (KillingBlowChart's useMemo depends on it).
  const filteredRuns = useMemo(() => filterRuns(data.runs, filter), [data.runs, filter])
  const countedRuns = useMemo(
    () => withCountedDeaths(filteredRuns, includeTankDeaths),
    [filteredRuns, includeTankDeaths],
  )

  return (
    <div className="grid gap-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 className="flex items-center gap-2 text-lg font-semibold">
          Runs
          {newRunKeys.size > 0 && (
            <span className="flex items-center gap-1 rounded-full bg-primary/15 px-2 py-0.5 text-xs font-medium text-primary">
              <Sparkles className="size-3" aria-hidden /> {newRunKeys.size} new
            </span>
          )}
        </h2>
        <div className="flex flex-wrap items-center gap-3">
          <TankDeathToggle
            checked={includeTankDeaths}
            onChange={setIncludeTankDeaths}
            windowMs={data.tankDeathWindowMs}
          />
          <StatusFilter runs={data.runs} value={filter} onChange={setFilter} />
        </div>
      </div>
      <RunsSummary runs={countedRuns} />
      <KillingBlowChart runs={countedRuns} />
      {/* Changing `key` remounts the table, which resets its page and expanded rows. */}
      <RunsTable
        key={`${data.character}-${data.realm}-${data.region}-${filter}`}
        runs={filteredRuns}
        includeTankDeaths={includeTankDeaths}
        newRunKeys={newRunKeys}
      />
    </div>
  )
}