import { PartyPopper, Skull } from "lucide-react"
import type { Death } from "@/lib/api"

export function DeathList({ deaths }: { deaths: Death[] }) {
  if (deaths.length === 0) {
    return (
      <p className="flex items-center gap-2 text-sm font-medium text-success">
        <PartyPopper className="size-4" aria-hidden /> No deaths
      </p>
    )
  }

  return (
    <ul className="grid gap-1.5 sm:grid-cols-2" aria-label="Deaths">
      {deaths.map((death) => (
        <li
          key={`${death.offsetMs}-${death.killingBlow}`}
          className="flex items-center gap-3 rounded-md bg-muted/50 px-3 py-1.5 text-sm"
        >
          <Skull className="size-4 shrink-0 text-destructive" aria-hidden />
          <span className="w-12 font-mono tabular-nums text-muted-foreground">{death.time}</span>
          {death.abilityId ? (
            <a
              href={`https://www.wowhead.com/spell=${death.abilityId}`}
              target="_blank"
              rel="noreferrer"
              className="truncate font-medium hover:underline"
            >
              {death.killingBlow}
            </a>
          ) : (
            <span className="truncate font-medium">{death.killingBlow}</span>
          )}
        </li>
      ))}
    </ul>
  )
}
