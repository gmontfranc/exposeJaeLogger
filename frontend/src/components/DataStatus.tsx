import type { ReactNode } from "react"
import { Database, LoaderCircle, TriangleAlert } from "lucide-react"
import type { DataNotice } from "@/lib/api"

interface DataStatusProps {
  notice: DataNotice | null
  /** Warcraft Logs is being checked in the background while (stored) data is shown. */
  isRefreshing: boolean
  /** The background check failed; what is shown is what was stored. */
  refreshError: Error | null
}

/**
 * Tells the user how fresh the data on screen is. Graceful degradation: when Warcraft Logs fails we keep
 * showing what we have and say so, instead of replacing everything with an error.
 */
export function DataStatus({ notice, isRefreshing, refreshError }: DataStatusProps) {
  if (isRefreshing) {
    return (
      <p role="status" className="flex items-center gap-2 text-sm text-muted-foreground">
        <LoaderCircle className="size-4 animate-spin" aria-hidden />
        Showing stored data, checking Warcraft Logs for new reports…
      </p>
    )
  }

  if (refreshError) {
    return (
      <Banner>
        Could not refresh from Warcraft Logs ({refreshError.message.replace(/\.$/, "")}). Showing stored data, which may be out of date.
      </Banner>
    )
  }

  if (!notice || notice.reason === "STORED_ONLY") return null

  const skipped = [
    notice.skippedReports > 0 && `${notice.skippedReports} report${notice.skippedReports > 1 ? "s" : ""}`,
    notice.skippedRuns > 0 && `${notice.skippedRuns} run${notice.skippedRuns > 1 ? "s" : ""}`,
  ].filter(Boolean)
  return (
    <Banner>
      {notice.message}
      {skipped.length > 0 && ` Not loaded yet: ${skipped.join(" and ")}.`}
    </Banner>
  )
}

function Banner({ children }: { children: ReactNode }) {
  return (
    <p
      role="status"
      className="flex items-start gap-2 rounded-lg border border-warning/40 bg-warning/10 px-3 py-2 text-sm text-warning"
    >
      <TriangleAlert className="mt-0.5 size-4 shrink-0" aria-hidden />
      <span>{children}</span>
      <Database className="mt-0.5 ml-auto size-4 shrink-0 opacity-60" aria-hidden />
    </p>
  )
}
