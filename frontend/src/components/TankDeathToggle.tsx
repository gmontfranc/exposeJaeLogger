import { Shield } from "lucide-react"

interface TankDeathToggleProps {
  checked: boolean
  onChange: (checked: boolean) => void
  windowMs: number
}

/** A native checkbox styled as a pill: accessible for free (keyboard, screen readers, label click). */
export function TankDeathToggle({ checked, onChange, windowMs }: TankDeathToggleProps) {
  const seconds = Math.round(windowMs / 1000)
  return (
    <label
      className="inline-flex cursor-pointer items-center gap-2 rounded-lg border bg-muted/40 px-3 py-2 text-sm font-medium has-focus-visible:ring-2 has-focus-visible:ring-ring"
      title={`Deaths within ${seconds}s after a tank died are usually not your fault and are not counted by default.`}
    >
      <input
        type="checkbox"
        className="size-4 accent-primary"
        checked={checked}
        onChange={(event) => onChange(event.target.checked)}
      />
      <Shield className="size-4 text-muted-foreground" aria-hidden />
      Count deaths after a tank death
      <span className="text-xs font-normal text-muted-foreground">({seconds}s)</span>
    </label>
  )
}