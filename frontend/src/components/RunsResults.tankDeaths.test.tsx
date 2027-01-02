import { render, screen, within } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { describe, expect, it } from "vitest"
import { RunsResults } from "@/components/RunsResults"
import type { RunsResponse } from "@/lib/api"
import { makeRun } from "@/test/fixtures"

const data: RunsResponse = {
  character: "Jae",
  realm: "tarren-mill",
  region: "eu",
  minKeyLevel: 10,
  tankDeathWindowMs: 20_000,
  notice: null,
  runs: [
    makeRun({
      fightId: 1,
      dungeon: "Wipe Key",
      deaths: [
        { time: "1:00", offsetMs: 60_000, killingBlow: "Fireball", abilityId: null, afterTankDeath: null },
        {
          time: "2:05",
          offsetMs: 125_000,
          killingBlow: "Melee",
          abilityId: null,
          afterTankDeath: { tank: "Tanky", time: "2:00" },
        },
      ],
    }),
    makeRun({
      fightId: 2,
      dungeon: "Tank Only Key",
      deaths: [
        {
          time: "5:03",
          offsetMs: 303_000,
          killingBlow: "Melee",
          abilityId: null,
          afterTankDeath: { tank: "Tanky", time: "5:00" },
        },
      ],
    }),
  ],
}

function statValue(label: string) {
  return screen.getByText(label, { selector: "p" }).nextElementSibling!
}

describe("RunsResults tank deaths", () => {
  it("does not count deaths right after a tank death, unless the toggle is on", async () => {
    const user = userEvent.setup()
    render(<RunsResults data={data} />)

    const toggle = screen.getByRole("checkbox", { name: /count deaths after a tank death/i })
    expect(toggle).not.toBeChecked()
    expect(toggle.closest("label")).toHaveTextContent("(20s)")

    const chart = screen.getByRole("list", { name: "Killing blows" })
    expect(within(chart).getByText("Fireball")).toBeInTheDocument()
    expect(within(chart).queryByText("Melee")).not.toBeInTheDocument()
    expect(statValue("Deaths")).toHaveTextContent("1")
    expect(statValue("Deathless runs")).toHaveTextContent("1")

    const row = screen.getByRole("row", { name: /Wipe Key/ })
    expect(row).toHaveTextContent("1+1")

    await user.click(within(row).getByRole("button", { name: /show deaths/i }))
    const deaths = screen.getByRole("list", { name: "Deaths" })
    expect(within(deaths).getByText(/after tank death \(Tanky at 2:00\)/)).toHaveTextContent("not counted")

    await user.click(toggle)
    expect(within(screen.getByRole("list", { name: "Killing blows" })).getByText("Melee")).toBeInTheDocument()
    expect(statValue("Deaths")).toHaveTextContent("3")
    expect(statValue("Deathless runs")).toHaveTextContent("0")
    expect(screen.getByRole("row", { name: /Wipe Key/ })).toHaveTextContent("2")
    expect(within(deaths).getByText(/after tank death/)).not.toHaveTextContent("not counted")
  })
})