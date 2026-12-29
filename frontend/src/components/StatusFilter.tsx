import type { Run } from "@/lib/api"
import { filterRuns, STATUS_FILTERS, type StatusFilter as Filter } from "@/lib/runs"
import { cn } from "@/lib/utils"

const LABELS: Record<Filter, string> = {
  all: "All",
  completed: "Completed",
  incomplete: "Not completed",
}

interface StatusFilterProps {
  runs: Run[]
  value: Filter
  onChange: (value: Filter) => void
}

/** Segmented control: All / Completed / Not completed, each with its run count. */
export function StatusFilter({ runs, value, onChange }: StatusFilterProps) {
  return (
    <div role="group" aria-label="Filter runs by completion" className="inline-flex rounded-lg border bg-muted/40 p-1">
      {STATUS_FILTERS.map((filter) => {
        const active = filter === value
        return (
          <button
            key={filter}
            type="button"
            aria-pressed={active}
            onClick={() => onChange(filter)}
            className={cn(
              "inline-flex items-center gap-1.5 rounded-md px-3 py-1.5 text-sm font-medium transition-colors focus-visible:ring-2 focus-visible:ring-ring focus-visible:outline-none",
              active ? "bg-background text-foreground shadow-sm" : "text-muted-foreground hover:text-foreground",
            )}
          >
            {LABELS[filter]}
            <span className="rounded bg-muted px-1.5 text-xs tabular-nums">{filterRuns(runs, filter).length}</span>
          </button>
        )
      })}
    </div>
  )
}
