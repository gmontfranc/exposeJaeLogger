import type { ReactNode } from "react"
import { Ban, Check, Hourglass } from "lucide-react"
import { Badge } from "@/components/ui/badge"
import type { Run } from "@/lib/api"

/** On narrow screens only the icon is shown; the label stays available to screen readers. */
function Label({ children }: { children: ReactNode }) {
  return <span className="sr-only sm:not-sr-only">{children}</span>
}

export function RunStatusBadge({ run }: { run: Pick<Run, "status" | "upgrades"> }) {
  switch (run.status) {
    case "TIMED":
      return (
        <Badge variant="success" title={`Timed, keystone upgraded by ${run.upgrades}`}>
          <Check aria-hidden /> <Label>Timed {"+".repeat(Math.max(1, run.upgrades))}</Label>
        </Badge>
      )
    case "DEPLETED":
      return (
        <Badge variant="warning" title="Completed over time">
          <Hourglass aria-hidden /> <Label>Depleted</Label>
        </Badge>
      )
    case "INCOMPLETE":
      return (
        <Badge variant="outline" className="text-muted-foreground" title="Abandoned or not finished">
          <Ban aria-hidden /> <Label>Not completed</Label>
        </Badge>
      )
  }
}
