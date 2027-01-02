import { useEffect, useRef, useState } from "react"
import type { RunsResponse } from "@/lib/api"
import { runKey } from "@/lib/runs"

/**
 * Keys of runs that appeared while the results were on screen (e.g. the background refresh found a new
 * report), so the table can highlight them. Only runs newer than everything shown before count as new:
 * widening a filter or asking for more reports reveals older runs, which are not "new".
 */
export function useNewRuns(data: RunsResponse | undefined): ReadonlySet<string> {
  const previous = useRef<{ id: string; newest: number } | null>(null)
  const [newKeys, setNewKeys] = useState<ReadonlySet<string>>(() => new Set())

  useEffect(() => {
    if (!data) return
    const id = [data.character, data.realm, data.region, data.minKeyLevel].join("|").toLowerCase()
    const newest = Math.max(0, ...data.runs.map((run) => run.startedAt ?? 0))
    const before = previous.current
    previous.current = { id, newest }

    if (before === null || before.id !== id) {
      setNewKeys(new Set())
      return
    }
    const added = data.runs.filter((run) => (run.startedAt ?? 0) > before.newest).map(runKey)
    if (added.length > 0) {
      setNewKeys((keys) => new Set([...keys, ...added]))
    }
  }, [data])

  return newKeys
}
