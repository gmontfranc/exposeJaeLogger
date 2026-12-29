import { render, screen, within } from "@testing-library/react"
import { describe, expect, it } from "vitest"
import { RunCard } from "@/components/RunCard"
import type { Run } from "@/lib/api"

const baseRun: Run = {
  reportCode: "abc123",
  fightId: 7,
  dungeon: "Ara-Kara, City of Echoes",
  keyLevel: 12,
  startedAt: Date.UTC(2026, 0, 15, 20, 30),
  durationMs: 1_800_000,
  url: "https://www.warcraftlogs.com/reports/abc123?fight=7",
  deaths: [],
}

describe("RunCard", () => {
  it("shows key level, dungeon, duration and a link to the log", () => {
    render(<RunCard run={baseRun} />)

    expect(screen.getByText("+12")).toBeInTheDocument()
    expect(screen.getByText("Ara-Kara, City of Echoes")).toBeInTheDocument()
    expect(screen.getByText("30:00")).toBeInTheDocument()
    expect(screen.getByRole("link", { name: /view log/i })).toHaveAttribute("href", baseRun.url)
  })

  it('says "No deaths" for a clean run', () => {
    render(<RunCard run={baseRun} />)

    expect(screen.getByText("No deaths")).toBeInTheDocument()
    expect(screen.queryByRole("list", { name: "Deaths" })).not.toBeInTheDocument()
  })

  it("lists each death with its time and killing blow", () => {
    render(
      <RunCard
        run={{
          ...baseRun,
          deaths: [
            { time: "1:23", offsetMs: 83_000, killingBlow: "Shadow Bolt", abilityId: 12345 },
            { time: "3:20", offsetMs: 200_000, killingBlow: "unknown", abilityId: null },
          ],
        }}
      />,
    )

    const items = within(screen.getByRole("list", { name: "Deaths" })).getAllByRole("listitem")
    expect(items).toHaveLength(2)
    expect(items[0]).toHaveTextContent("1:23")
    expect(within(items[0]).getByRole("link", { name: "Shadow Bolt" })).toHaveAttribute(
      "href",
      "https://www.wowhead.com/spell=12345",
    )
    expect(items[1]).toHaveTextContent("unknown")
    expect(screen.queryByText("No deaths")).not.toBeInTheDocument()
  })
})
