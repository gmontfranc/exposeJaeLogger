import { renderHook } from "@testing-library/react"
import { describe, expect, it } from "vitest"
import { useNewRuns } from "@/hooks/useNewRuns"
import type { RunsResponse } from "@/lib/api"
import { makeRun } from "@/test/fixtures"

const stored: RunsResponse = {
  character: "Jae",
  realm: "tarren-mill",
  region: "eu",
  minKeyLevel: 10,
  tankDeathWindowMs: 20_000,
  notice: { reason: "STORED_ONLY", message: "", skippedReports: 0, skippedRuns: 0 },
  runs: [makeRun({ fightId: 1, startedAt: 1_000 })],
}

describe("useNewRuns", () => {
  it("marks runs newer than everything shown before, not older ones revealed later", () => {
    const { result, rerender } = renderHook(({ data }) => useNewRuns(data), { initialProps: { data: stored } })
    expect(result.current.size).toBe(0)

    const live = {
      ...stored,
      notice: null,
      runs: [makeRun({ fightId: 2, startedAt: 2_000 }), makeRun({ fightId: 1, startedAt: 1_000 }), makeRun({ fightId: 0, startedAt: 500 })],
    }
    rerender({ data: live })
    expect([...result.current]).toEqual(["abc123-2"])

    rerender({ data: { ...live, character: "Other" } })
    expect(result.current.size).toBe(0)
  })
})
