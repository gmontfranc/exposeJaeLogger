import { Fragment, useState } from "react"
import { ChevronDown, ChevronLeft, ChevronRight, ExternalLink } from "lucide-react"
import { DeathList } from "@/components/DeathList"
import { RunStatusBadge } from "@/components/RunStatusBadge"
import { Button } from "@/components/ui/button"
import type { Run } from "@/lib/api"
import { countedDeaths, runKey } from "@/lib/runs"
import { cn, formatDuration } from "@/lib/utils"

const dateFormat = new Intl.DateTimeFormat(undefined, { dateStyle: "medium", timeStyle: "short" })

interface RunsTableProps {
  runs: Run[]
  pageSize?: number
  /** Whether deaths right after a tank death count in the "Deaths" column. */
  includeTankDeaths?: boolean
  /** Runs found by the latest background refresh: highlighted. They are the newest, so on the first page. */
  newRunKeys?: ReadonlySet<string>
}

/**
 * One compact row per run; click a row to expand its deaths. Paginated so 50+ runs don't turn into an
 * endless scroll. Parents reset the page (and expanded rows) by changing this component's `key`.
 */
export function RunsTable({ runs, pageSize = 10, includeTankDeaths = false, newRunKeys }: RunsTableProps) {
  const [page, setPage] = useState(0)
  const [expanded, setExpanded] = useState<ReadonlySet<string>>(() => new Set())

  const pageCount = Math.max(1, Math.ceil(runs.length / pageSize))
  const currentPage = Math.min(page, pageCount - 1)
  const firstIndex = currentPage * pageSize
  const visibleRuns = runs.slice(firstIndex, firstIndex + pageSize)

  function toggle(key: string) {
    setExpanded((previous) => {
      const next = new Set(previous)
      if (next.has(key)) {
        next.delete(key)
      } else {
        next.add(key)
      }
      return next
    })
  }

  if (runs.length === 0) {
    return <p className="py-8 text-center text-sm text-muted-foreground">No runs match this filter.</p>
  }

  return (
    <div className="grid gap-3">
      <div className="overflow-x-auto rounded-xl border bg-card">
        <table className="w-full text-sm">
          <thead className="border-b bg-muted/40 text-left text-xs uppercase tracking-wide text-muted-foreground">
            <tr>
              <th scope="col" className="w-8 px-2 py-2 sm:px-3">
                <span className="sr-only">Expand</span>
              </th>
              <th scope="col" className="px-2 py-2">Key</th>
              <th scope="col" className="px-2 py-2">Dungeon</th>
              <th scope="col" className="hidden px-2 py-2 md:table-cell">Date</th>
              <th scope="col" className="hidden px-2 py-2 sm:table-cell">Time</th>
              <th scope="col" className="px-2 py-2">Status</th>
              <th scope="col" className="px-2 py-2 text-right">Deaths</th>
              <th scope="col" className="px-1 py-2 sm:px-3">
                <span className="sr-only">Log</span>
              </th>
            </tr>
          </thead>
          <tbody>
            {visibleRuns.map((run) => {
              const key = runKey(run)
              const isOpen = expanded.has(key)
              const isNew = newRunKeys?.has(key) ?? false
              const detailsId = `run-details-${key}`
              const deathCount = countedDeaths(run, includeTankDeaths).length
              const excusedCount = run.deaths.length - deathCount
              return (
                <Fragment key={key}>
                  <tr
                    className={cn(
                      "cursor-pointer border-b transition-colors last:border-b-0 hover:bg-muted/40",
                      isOpen && "bg-muted/30",
                      isNew && "bg-primary/10 shadow-[inset_3px_0_0_var(--color-primary)]",
                    )}
                    data-new={isNew || undefined}
                    onClick={() => toggle(key)}
                  >
                    <td className="px-2 py-2 sm:px-3">
                      <button
                        type="button"
                        aria-expanded={isOpen}
                        aria-controls={detailsId}
                        aria-label={`${isOpen ? "Hide" : "Show"} deaths for +${run.keyLevel} ${run.dungeon}`}
                        className="grid size-6 place-items-center rounded-md hover:bg-accent focus-visible:ring-2 focus-visible:ring-ring focus-visible:outline-none"
                        onClick={(event) => {
                          event.stopPropagation()
                          toggle(key)
                        }}
                      >
                        <ChevronDown
                          className={cn("size-4 transition-transform", isOpen && "rotate-180")}
                          aria-hidden
                        />
                      </button>
                    </td>
                    <td className="px-2 py-2 font-semibold tabular-nums">
                      +{run.keyLevel}
                      {isNew && <span className="sr-only"> (new)</span>}
                    </td>
                    <td className="max-w-28 truncate px-2 py-2 font-medium sm:max-w-56" title={run.dungeon}>
                      {run.dungeon}
                    </td>
                    <td className="hidden px-2 py-2 whitespace-nowrap text-muted-foreground md:table-cell">
                      {run.startedAt !== null ? dateFormat.format(new Date(run.startedAt)) : "—"}
                    </td>
                    <td className="hidden px-2 py-2 font-mono tabular-nums text-muted-foreground sm:table-cell">
                      {run.durationMs !== null ? formatDuration(run.durationMs) : "—"}
                    </td>
                    <td className="px-2 py-2">
                      <RunStatusBadge run={run} />
                    </td>
                    <td
                      className={cn(
                        "px-2 py-2 text-right font-semibold tabular-nums",
                        deathCount === 0 ? "text-success" : "text-destructive",
                      )}
                    >
                      {deathCount}
                      {excusedCount > 0 && (
                        <span
                          className="ml-1 text-xs font-normal text-muted-foreground"
                          title={`${excusedCount} more right after a tank death, not counted`}
                        >
                          +{excusedCount}
                        </span>
                      )}
                    </td>
                    <td className="px-1 py-2 text-right sm:px-3">
                      <Button asChild variant="ghost" size="sm" onClick={(event) => event.stopPropagation()}>
                        <a href={run.url} target="_blank" rel="noreferrer" aria-label={`View log for +${run.keyLevel} ${run.dungeon}`}>
                          <span className="hidden sm:inline">Log</span> <ExternalLink />
                        </a>
                      </Button>
                    </td>
                  </tr>
                  {isOpen && (
                    <tr id={detailsId} className="border-b bg-muted/20 last:border-b-0">
                      <td colSpan={8} className="px-4 py-3 sm:pl-12">
                        <DeathList deaths={run.deaths} includeTankDeaths={includeTankDeaths} />
                      </td>
                    </tr>
                  )}
                </Fragment>
              )
            })}
          </tbody>
        </table>
      </div>

      {pageCount > 1 && (
        <nav className="flex items-center justify-between gap-3 text-sm" aria-label="Pagination">
          <p className="text-muted-foreground tabular-nums">
            {firstIndex + 1}–{firstIndex + visibleRuns.length} of {runs.length} runs
          </p>
          <div className="flex items-center gap-2">
            <Button
              variant="outline"
              size="sm"
              onClick={() => setPage(currentPage - 1)}
              disabled={currentPage === 0}
              aria-label="Previous page"
            >
              <ChevronLeft /> Prev
            </Button>
            <span className="tabular-nums text-muted-foreground">
              {currentPage + 1} / {pageCount}
            </span>
            <Button
              variant="outline"
              size="sm"
              onClick={() => setPage(currentPage + 1)}
              disabled={currentPage === pageCount - 1}
              aria-label="Next page"
            >
              Next <ChevronRight />
            </Button>
          </div>
        </nav>
      )}
    </div>
  )
}
