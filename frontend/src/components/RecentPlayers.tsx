import { History, X } from "lucide-react"
import { toRealmSlug, type CharacterParams } from "@/lib/api"
import { cn } from "@/lib/utils"

export const MAX_RECENT_PLAYERS = 8

export function sameCharacter(a: CharacterParams, b: CharacterParams): boolean {
  return (
    a.name.trim().toLowerCase() === b.name.trim().toLowerCase() &&
    toRealmSlug(a.realm) === toRealmSlug(b.realm) &&
    a.region === b.region
  )
}

/** Puts `player` first (most recent), without duplicates, keeping at most MAX_RECENT_PLAYERS entries. */
export function addRecentPlayer(players: CharacterParams[], player: CharacterParams): CharacterParams[] {
  const entry = { name: player.name.trim(), realm: player.realm.trim(), region: player.region }
  return [entry, ...players.filter((other) => !sameCharacter(other, entry))].slice(0, MAX_RECENT_PLAYERS)
}

interface RecentPlayersProps {
  players: CharacterParams[]
  /** The character currently shown, highlighted in the list. */
  current?: CharacterParams | null
  onSelect: (player: CharacterParams) => void
  onRemove: (player: CharacterParams) => void
}

/** Characters searched before (kept in localStorage): one click searches them again. */
export function RecentPlayers({ players, current, onSelect, onRemove }: RecentPlayersProps) {
  if (players.length === 0) return null

  return (
    <div className="flex flex-wrap items-center gap-2">
      <span className="flex items-center gap-1.5 text-sm text-muted-foreground">
        <History className="size-4" aria-hidden /> Recent
      </span>
      <ul className="flex flex-wrap gap-2" aria-label="Recently scanned players">
        {players.map((player) => {
          const label = `${player.name} (${player.realm}, ${player.region.toUpperCase()})`
          const active = current != null && sameCharacter(player, current)
          return (
            <li
              key={`${player.name}|${toRealmSlug(player.realm)}|${player.region}`.toLowerCase()}
              className={cn(
                "flex items-center rounded-full border text-sm transition-colors",
                active ? "border-primary/60 bg-primary/10" : "bg-card hover:bg-muted/60",
              )}
            >
              <button
                type="button"
                className="rounded-l-full py-1 pr-1 pl-3 focus-visible:ring-2 focus-visible:ring-ring focus-visible:outline-none"
                aria-current={active || undefined}
                title={`Show ${label}`}
                onClick={() => onSelect(player)}
              >
                <span className="font-medium">{player.name}</span>{" "}
                <span className="text-muted-foreground">
                  {player.realm} · {player.region.toUpperCase()}
                </span>
              </button>
              <button
                type="button"
                className="mr-1 grid size-6 place-items-center rounded-full text-muted-foreground hover:bg-accent hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring focus-visible:outline-none"
                aria-label={`Remove ${label} from recent players`}
                onClick={() => onRemove(player)}
              >
                <X className="size-3.5" aria-hidden />
              </button>
            </li>
          )
        })}
      </ul>
    </div>
  )
}
