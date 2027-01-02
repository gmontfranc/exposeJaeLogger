import { CalendarDays, Info, KeyRound, Target, TriangleAlert } from "lucide-react"
import { Badge } from "@/components/ui/badge"
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card"
import type { ResilienceResponse } from "@/lib/api"
import { cn, formatHours } from "@/lib/utils"

const dateFormat = new Intl.DateTimeFormat(undefined, { dateStyle: "medium" })

/**
 * Resilience N = every dungeon of the season timed at +N or higher. For each level reached we show the
 * *effective* effort: keys actually played and days actually played, not just the calendar span.
 */
export function ResilienceView({ data }: { data: ResilienceResponse }) {
  const levels = [...data.levels].reverse()
  const limiting = limitingDungeons(data.dungeons)
  const dayStart = `${String(data.dayStartHour).padStart(2, "0")}:00`

  return (
    <div className="grid gap-6">
      <Card>
        <CardContent className="flex flex-wrap items-center justify-between gap-6 pt-5">
          <div className="grid gap-1">
            <p className="text-sm text-muted-foreground">{data.season.name}</p>
            <p className="text-4xl font-bold tabular-nums">
              {data.resilience !== null ? `Resilience +${data.resilience}` : "No resilience yet"}
            </p>
            <p className="text-sm text-muted-foreground">
              {data.resilience !== null
                ? `Every dungeon timed at +${data.resilience} or higher.`
                : "Time every dungeon of the season to reach your first resilience level."}
            </p>
          </div>
          <dl className="grid grid-cols-2 gap-x-6 gap-y-1 text-sm">
            <dt className="text-muted-foreground">Keys counted</dt>
            <dd className="text-right font-semibold tabular-nums">{data.keysCounted}</dd>
            <dt className="text-muted-foreground">Reports scanned</dt>
            <dd className="text-right font-semibold tabular-nums">{data.reportsScanned}</dd>
          </dl>
        </CardContent>
      </Card>

      <p className="flex items-start gap-2 text-sm text-muted-foreground">
        <Info className="mt-0.5 size-4 shrink-0" aria-hidden />
        <span>
          Only logged keys are counted: keys that nobody in the group uploaded to Warcraft Logs are invisible here, so
          real effort may be higher. Days are counted in your time zone ({data.timeZone}) and start at {dayStart}, so a
          late-night session that goes past midnight counts as one day.
        </span>
      </p>

      {data.truncated && (
        <p className="flex items-start gap-2 rounded-lg border border-warning/40 bg-warning/10 px-3 py-2 text-sm text-warning">
          <TriangleAlert className="mt-0.5 size-4 shrink-0" aria-hidden />
          The report limit was reached before the start of the season: older keys may be missing.
        </p>
      )}

      {data.nextLevel && (
        <Card>
          <CardHeader>
            <CardTitle className="flex items-center gap-2">
              <Target className="size-5 text-primary" aria-hidden /> Next: +{data.nextLevel.level}
            </CardTitle>
            <CardDescription>
              {data.nextLevel.missing.length === 0
                ? "Nothing missing."
                : `${data.nextLevel.missing.length} dungeon${data.nextLevel.missing.length > 1 ? "s" : ""} still to time at +${data.nextLevel.level} or higher`}
            </CardDescription>
          </CardHeader>
          <CardContent>
            <ul className="flex flex-wrap gap-2" aria-label="Missing dungeons">
              {data.nextLevel.missing.map((dungeon) => (
                <li key={dungeon.encounterId}>
                  <Badge variant="outline" className="py-1 text-sm font-medium">
                    {dungeon.name}
                    <span className="font-normal text-muted-foreground">
                      {dungeon.bestTimedLevel !== null ? `best +${dungeon.bestTimedLevel}` : "never timed"}
                    </span>
                  </Badge>
                </li>
              ))}
            </ul>
          </CardContent>
        </Card>
      )}

      <Card>
        <CardHeader>
          <CardTitle>Highest timed level per dungeon</CardTitle>
          {limiting.size > 0 && (
            <CardDescription>The highlighted dungeons are the lowest: they hold your resilience back.</CardDescription>
          )}
        </CardHeader>
        <CardContent>
          <ul className="grid gap-2 sm:grid-cols-2" aria-label="Dungeons">
            {data.dungeons.map((dungeon) => {
              const isLowest = limiting.has(dungeon.encounterId)
              return (
                <li
                  key={dungeon.encounterId}
                  data-lowest={isLowest || undefined}
                  className={cn(
                    "flex items-center justify-between gap-3 rounded-md bg-muted/50 px-3 py-2 text-sm",
                    isLowest && "bg-warning/10 ring-1 ring-warning/50",
                  )}
                >
                  <span className="truncate font-medium" title={dungeon.name}>
                    {dungeon.name}
                    {isLowest && <span className="sr-only"> (lowest)</span>}
                  </span>
                  <span
                    className={cn(
                      "font-semibold tabular-nums",
                      dungeon.bestTimedLevel === null
                        ? "text-muted-foreground"
                        : isLowest
                          ? "text-warning"
                          : "text-success",
                    )}
                  >
                    {dungeon.bestTimedLevel !== null ? `+${dungeon.bestTimedLevel}` : "—"}
                  </span>
                </li>
              )
            })}
          </ul>
        </CardContent>
      </Card>

      <Card>
        <CardHeader>
          <CardTitle>Effort per level</CardTitle>
          <CardDescription>
            From your first timed key at that level to the key that completed the set. Every key played in between
            counts, timed or not.
          </CardDescription>
        </CardHeader>
        <CardContent>
          {levels.length === 0 ? (
            <p className="text-sm text-muted-foreground">No resilience level reached yet this season.</p>
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-sm">
                <thead className="border-b text-left text-xs uppercase tracking-wide text-muted-foreground">
                  <tr>
                    <th scope="col" className="px-2 py-2">
                      Level
                    </th>
                    <th scope="col" className="px-2 py-2 text-right">
                      <KeyRound className="inline size-3.5" aria-hidden /> Keys
                    </th>
                    <th scope="col" className="hidden px-2 py-2 text-right sm:table-cell">
                      Timed
                    </th>
                    <th scope="col" className="px-2 py-2 text-right">
                      Time in keys
                    </th>
                    <th scope="col" className="px-2 py-2 text-right">
                      <span
                        title={`Days with at least one key. A day runs from ${dayStart} to ${dayStart} the next morning.`}
                      >
                        <CalendarDays className="inline size-3.5" aria-hidden /> Days played
                      </span>
                    </th>
                    <th scope="col" className="hidden px-2 py-2 text-right md:table-cell">
                      <span title={`Days from the first to the last key, days starting at ${dayStart}.`}>
                        Calendar days
                      </span>
                    </th>
                    <th scope="col" className="hidden px-2 py-2 lg:table-cell">
                      Reached
                    </th>
                  </tr>
                </thead>
                <tbody>
                  {levels.map((level) => (
                    <tr key={level.level} className="border-b last:border-b-0">
                      <td className="px-2 py-2 font-semibold tabular-nums">+{level.level}</td>
                      <td className="px-2 py-2 text-right tabular-nums">{level.keysPlayed}</td>
                      <td className="hidden px-2 py-2 text-right tabular-nums text-muted-foreground sm:table-cell">
                        {level.timedKeys}
                      </td>
                      <td className="px-2 py-2 text-right font-mono tabular-nums">{formatHours(level.timeInKeysMs)}</td>
                      <td className="px-2 py-2 text-right font-semibold tabular-nums">{level.daysPlayed}</td>
                      <td className="hidden px-2 py-2 text-right tabular-nums text-muted-foreground md:table-cell">
                        {level.calendarDays}
                      </td>
                      <td className="hidden px-2 py-2 whitespace-nowrap text-muted-foreground lg:table-cell">
                        {dateFormat.format(new Date(level.reachedAt))}
                        {level.completedWith && <span> · {level.completedWith}</span>}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </CardContent>
      </Card>
    </div>
  )
}

/**
 * The dungeon(s) that define the current resilience: never timed ones if any, otherwise those with the
 * lowest highest-timed level. Nothing is highlighted when every dungeon is at the same level.
 */
export function limitingDungeons(dungeons: ResilienceResponse["dungeons"]): ReadonlySet<number> {
  if (dungeons.length === 0) return new Set()
  const levels = dungeons.map((dungeon) => dungeon.bestTimedLevel ?? -1)
  const lowest = Math.min(...levels)
  if (lowest === Math.max(...levels)) return new Set()
  return new Set(dungeons.filter((_, i) => levels[i] === lowest).map((dungeon) => dungeon.encounterId))
}
