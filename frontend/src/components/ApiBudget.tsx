import { useEffect, useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { Gauge } from "lucide-react"
import { fetchRateLimit } from "@/lib/api"
import { cn } from "@/lib/utils"

export const RATE_LIMIT_QUERY_KEY = ["rateLimit"] as const

/**
 * The Warcraft Logs point budget. The backend learns it for free from every regular query (they all ask for
 * rateLimitData too), so polling this every few minutes costs (almost) nothing.
 */
export function ApiBudget() {
  const { data } = useQuery({
    queryKey: RATE_LIMIT_QUERY_KEY,
    queryFn: ({ signal }) => fetchRateLimit(signal),
    staleTime: 60 * 1000,
    refetchInterval: 5 * 60 * 1000,
    retry: false,
  })
  const now = useNow(data ? 1000 : null)

  if (!data) return null

  const spent = Math.round(data.pointsSpentThisHour)
  const ratio = data.limitPerHour > 0 ? spent / data.limitPerHour : 0
  const resetInMs = Math.max(0, data.resetsAt - now)
  return (
    <p
      className={cn(
        "flex items-center gap-2 rounded-full border bg-card px-3 py-1 text-xs tabular-nums text-muted-foreground",
        ratio >= 0.9 ? "border-destructive/50 text-destructive" : ratio >= 0.7 && "border-warning/50 text-warning",
      )}
      title="Warcraft Logs API points used this hour. When the budget is used up, stored data is shown instead."
    >
      <Gauge className="size-3.5" aria-hidden />
      <span>
        API {spent.toLocaleString()} / {data.limitPerHour.toLocaleString()} pts
      </span>
      <span aria-hidden>·</span>
      <span>resets in {formatCountdown(resetInMs)}</span>
    </p>
  )
}

export function formatCountdown(ms: number): string {
  const totalSeconds = Math.ceil(ms / 1000)
  const minutes = Math.floor(totalSeconds / 60)
  const seconds = totalSeconds % 60
  return `${minutes}:${String(seconds).padStart(2, "0")}`
}

/** The current time, re-rendering every `intervalMs` (or never when null). */
function useNow(intervalMs: number | null): number {
  const [now, setNow] = useState(() => Date.now())
  useEffect(() => {
    if (intervalMs === null) return
    const timer = window.setInterval(() => setNow(Date.now()), intervalMs)
    return () => window.clearInterval(timer)
  }, [intervalMs])
  return now
}
