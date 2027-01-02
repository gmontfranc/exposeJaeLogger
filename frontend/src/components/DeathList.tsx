import { PartyPopper, Shield, Skull } from "lucide-react"
import type { Death } from "@/lib/api"
import { cn } from "@/lib/utils"

interface DeathListProps {
  deaths: Death[]
  /** When false, deaths right after a tank death are greyed out (they are not counted). */
  includeTankDeaths?: boolean
}

export function DeathList({ deaths, includeTankDeaths = false }: DeathListProps) {
  if (deaths.length === 0) {
    return (
      <p className="flex items-center gap-2 text-sm font-medium text-success">
        <PartyPopper className="size-4" aria-hidden /> No deaths
      </p>
    )
  }

  return (
    <ul className="grid gap-1.5 sm:grid-cols-2" aria-label="Deaths">
      {deaths.map((death) => {
        const excused = death.afterTankDeath !== null
        const greyed = excused && !includeTankDeaths
        return (
          <li
            key={`${death.offsetMs}-${death.killingBlow}`}
            className={cn(
              "flex flex-wrap items-center gap-x-3 gap-y-0.5 rounded-md bg-muted/50 px-3 py-1.5 text-sm",
              greyed && "opacity-55",
            )}
          >
            <Skull className={cn("size-4 shrink-0", greyed ? "text-muted-foreground" : "text-destructive")} aria-hidden />
            <span className="w-12 font-mono tabular-nums text-muted-foreground">{death.time}</span>
            {death.abilityId ? (
              <a
                href={`https://www.wowhead.com/spell=${death.abilityId}`}
                target="_blank"
                rel="noreferrer"
                className={cn("truncate font-medium hover:underline", greyed && "line-through")}
              >
                {death.killingBlow}
              </a>
            ) : (
              <span className={cn("truncate font-medium", greyed && "line-through")}>{death.killingBlow}</span>
            )}
            {death.afterTankDeath && (
              <span className="inline-flex items-center gap-1 text-xs text-muted-foreground">
                <Shield className="size-3" aria-hidden />
                after tank death ({death.afterTankDeath.tank} at {death.afterTankDeath.time})
                {greyed && <span className="sr-only">, not counted</span>}
              </span>
            )}
          </li>
        )
      })}
    </ul>
  )
}