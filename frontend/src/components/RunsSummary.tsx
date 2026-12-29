import { Card, CardContent } from "@/components/ui/card"
import type { Run } from "@/lib/api"

export function RunsSummary({ runs }: { runs: Run[] }) {
  const totalDeaths = runs.reduce((sum, run) => sum + run.deaths.length, 0)
  const cleanRuns = runs.filter((run) => run.deaths.length === 0).length
  const timedRuns = runs.filter((run) => run.status === "TIMED").length
  const average = runs.length === 0 ? 0 : totalDeaths / runs.length

  const stats = [
    { label: "Runs", value: runs.length.toString() },
    { label: "Timed", value: timedRuns.toString() },
    { label: "Deaths", value: totalDeaths.toString() },
    { label: "Deaths / run", value: average.toFixed(1) },
    { label: "Deathless runs", value: cleanRuns.toString() },
  ]

  return (
    <div className="grid grid-cols-2 gap-3 sm:grid-cols-3 md:grid-cols-5">
      {stats.map((stat) => (
        <Card key={stat.label}>
          <CardContent className="pt-5">
            <p className="text-sm text-muted-foreground">{stat.label}</p>
            <p className="text-2xl font-semibold tabular-nums">{stat.value}</p>
          </CardContent>
        </Card>
      ))}
    </div>
  )
}
