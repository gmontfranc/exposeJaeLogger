import { describe, expect, it } from "vitest"
import { countKillingBlows } from "@/components/KillingBlowChart"
import type { Death, Run } from "@/lib/api"

const death = (killingBlow: string): Death => ({ time: "0:10", offsetMs: 10_000, killingBlow, abilityId: null, afterTankDeath: null })

const run = (...deaths: Death[]): Run => ({
  reportCode: "r",
  fightId: 1,
  dungeon: "d",
  keyLevel: 10,
  startedAt: null,
  durationMs: null,
  status: "TIMED",
  upgrades: 1,
  url: "u",
  deaths,
})

describe("countKillingBlows", () => {
  it("counts killing blows across runs, most frequent first", () => {
    const runs = [run(death("Cleave"), death("Shadow Bolt")), run(death("Shadow Bolt")), run()]

    expect(countKillingBlows(runs)).toEqual([
      { ability: "Shadow Bolt", count: 2 },
      { ability: "Cleave", count: 1 },
    ])
  })

  it("keeps only the top N", () => {
    const runs = [run(death("A"), death("B"), death("B"), death("C"), death("C"), death("C"))]

    expect(countKillingBlows(runs, 2).map((entry) => entry.ability)).toEqual(["C", "B"])
  })
})
