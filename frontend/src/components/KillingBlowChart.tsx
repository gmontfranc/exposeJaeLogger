import { useMemo } from "react"
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card"
import type { Run } from "@/lib/api"

export interface KillingBlowCount {
  ability: string
  count: number
}

/** Pure function, exported so it can be unit-tested without rendering anything. */
export function countKillingBlows(runs: Run[], top = 8): KillingBlowCount[] {
  const counts = new Map<string, number>()
  for (const run of runs) {
    for (const death of run.deaths) {
      counts.set(death.killingBlow, (counts.get(death.killingBlow) ?? 0) + 1)
    }
  }
  return [...counts.entries()]
    .map(([ability, count]) => ({ ability, count }))
    .sort((a, b) => b.count - a.count || a.ability.localeCompare(b.ability))
    .slice(0, top)
}

/** A dependency-free bar chart: each bar is just a div whose width is a percentage. */
export function KillingBlowChart({ runs }: { runs: Run[] }) {
  // useMemo: only recompute when `runs` changes, not on every render.
  const data = useMemo(() => countKillingBlows(runs), [runs])

  if (data.length === 0) {
    return null
  }
  const max = data[0].count

  return (
    <Card>
      <CardHeader>
        <CardTitle>Most frequent killing blows</CardTitle>
        <CardDescription>Across the runs in the table below</CardDescription>
      </CardHeader>
      <CardContent>
        <ul className="grid gap-2" aria-label="Killing blows">
          {data.map(({ ability, count }) => (
            <li key={ability} className="grid grid-cols-[minmax(0,10rem)_1fr_2rem] items-center gap-3 text-sm">
              <span className="truncate" title={ability}>
                {ability}
              </span>
              <div className="h-2.5 overflow-hidden rounded-full bg-muted">
                <div
                  className="h-full rounded-full bg-primary transition-[width] duration-500"
                  style={{ width: `${(count / max) * 100}%` }}
                />
              </div>
              <span className="text-right font-mono tabular-nums text-muted-foreground">{count}</span>
            </li>
          ))}
        </ul>
      </CardContent>
    </Card>
  )
}
