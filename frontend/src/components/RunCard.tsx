import { Clock, ExternalLink, PartyPopper, Skull } from "lucide-react"
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card"
import type { Run } from "@/lib/api"
import { cn, formatDuration } from "@/lib/utils"

const dateFormat = new Intl.DateTimeFormat(undefined, { dateStyle: "medium", timeStyle: "short" })

export function RunCard({ run }: { run: Run }) {
  const died = run.deaths.length > 0

  return (
    <Card className={cn("overflow-hidden border-l-4", died ? "border-l-destructive" : "border-l-success")}>
      <CardHeader className="flex-row items-start justify-between gap-4">
        <div className="flex items-start gap-3">
          <Badge variant="secondary" className="px-2.5 py-1 text-sm tabular-nums">
            +{run.keyLevel}
          </Badge>
          <div className="grid gap-1">
            <CardTitle>{run.dungeon}</CardTitle>
            <CardDescription className="flex flex-wrap items-center gap-x-3 gap-y-1">
              {run.startedAt !== null && <span>{dateFormat.format(new Date(run.startedAt))}</span>}
              {run.durationMs !== null && (
                <span className="inline-flex items-center gap-1">
                  <Clock className="size-3.5" /> {formatDuration(run.durationMs)}
                </span>
              )}
            </CardDescription>
          </div>
        </div>
        <Button asChild variant="outline" size="sm">
          <a href={run.url} target="_blank" rel="noreferrer">
            View log <ExternalLink />
          </a>
        </Button>
      </CardHeader>

      <CardContent>
        {died ? (
          <ul className="grid gap-1.5" aria-label="Deaths">
            {run.deaths.map((death) => (
              <li
                key={`${death.offsetMs}-${death.killingBlow}`}
                className="flex items-center gap-3 rounded-md bg-muted/50 px-3 py-2 text-sm"
              >
                <Skull className="size-4 shrink-0 text-destructive" aria-hidden />
                <span className="w-12 font-mono tabular-nums text-muted-foreground">{death.time}</span>
                {death.abilityId ? (
                  <a
                    href={`https://www.wowhead.com/spell=${death.abilityId}`}
                    target="_blank"
                    rel="noreferrer"
                    className="font-medium hover:underline"
                  >
                    {death.killingBlow}
                  </a>
                ) : (
                  <span className="font-medium">{death.killingBlow}</span>
                )}
              </li>
            ))}
          </ul>
        ) : (
          <p className="flex items-center gap-2 text-sm font-medium text-success">
            <PartyPopper className="size-4" aria-hidden /> No deaths
          </p>
        )}
      </CardContent>
    </Card>
  )
}
