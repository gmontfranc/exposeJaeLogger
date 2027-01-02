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
    makeRun({ fightId: 1, dungeon: "Timed Key", status: "TIMED", upgrades: 1 }),
    makeRun({ fightId: 2, dungeon: "Depleted Key", status: "DEPLETED", upgrades: 0 }),
    makeRun({
      fightId: 3,
      dungeon: "Abandoned Key",
      status: "INCOMPLETE",
      upgrades: 0,
      deaths: [{ time: "2:00", offsetMs: 120_000, killingBlow: "Cleave", abilityId: null, afterTankDeath: null }],
    }),
  ],
}

describe("RunsResults", () => {
  it("filters runs by completion and keeps the summary in sync", async () => {
    const user = userEvent.setup()
    render(<RunsResults data={data} />)

    const filters = screen.getByRole("group", { name: /filter runs/i })
    expect(within(filters).getByRole("button", { name: /^All/ })).toHaveAttribute("aria-pressed", "true")
    expect(screen.getAllByRole("button", { name: /show deaths/i })).toHaveLength(3)

    await user.click(within(filters).getByRole("button", { name: /^Completed/ }))
    expect(screen.getByText("Timed Key")).toBeInTheDocument()
    expect(screen.getByText("Depleted Key")).toBeInTheDocument()
    expect(screen.queryByText("Abandoned Key")).not.toBeInTheDocument()
    expect(screen.queryByRole("list", { name: "Killing blows" })).not.toBeInTheDocument()

    await user.click(within(filters).getByRole("button", { name: /^Not completed/ }))
    expect(screen.getByText("Abandoned Key")).toBeInTheDocument()
    expect(screen.queryByText("Timed Key")).not.toBeInTheDocument()
    expect(within(screen.getByRole("list", { name: "Killing blows" })).getByText("Cleave")).toBeInTheDocument()
  })

  it("shows how many runs each filter matches", () => {
    render(<RunsResults data={data} />)

    const filters = screen.getByRole("group", { name: /filter runs/i })
    expect(within(filters).getByRole("button", { name: /^All/ })).toHaveTextContent("3")
    expect(within(filters).getByRole("button", { name: /^Completed/ })).toHaveTextContent("2")
    expect(within(filters).getByRole("button", { name: /^Not completed/ })).toHaveTextContent("1")
  })
})
