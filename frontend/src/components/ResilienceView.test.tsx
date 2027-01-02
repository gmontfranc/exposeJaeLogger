import { render, screen, within } from "@testing-library/react"
import { describe, expect, it } from "vitest"
import { limitingDungeons, ResilienceView } from "@/components/ResilienceView"
import type { ResilienceResponse } from "@/lib/api"

const data: ResilienceResponse = {
  character: "Jae",
  realm: "tarren-mill",
  region: "eu",
  season: { zoneId: 45, name: "Mythic+ Season 3" },
  timeZone: "Europe/Paris",
  dayStartHour: 6,
  resilience: 12,
  dungeons: [
    { encounterId: 1, name: "Ara-Kara", bestTimedLevel: 14 },
    { encounterId: 2, name: "The Dawnbreaker", bestTimedLevel: 12 },
  ],
  levels: [
    {
      level: 12,
      startedAt: Date.UTC(2026, 0, 1),
      reachedAt: Date.UTC(2026, 0, 21),
      completedWith: "The Dawnbreaker",
      keysPlayed: 9,
      timedKeys: 5,
      timeInKeysMs: 5 * 3_600_000 + 30 * 60_000,
      daysPlayed: 3,
      calendarDays: 21,
    },
  ],
  nextLevel: { level: 13, missing: [{ encounterId: 2, name: "The Dawnbreaker", bestTimedLevel: 12 }] },
  reportsScanned: 40,
  keysCounted: 57,
  truncated: true,
  notice: null,
}

describe("ResilienceView", () => {
  it("shows the level reached, the effective effort and what is missing for the next level", () => {
    render(<ResilienceView data={data} />)

    expect(screen.getByText("Resilience +12")).toBeInTheDocument()
    expect(screen.getByText(/only logged keys are counted/i)).toHaveTextContent("Europe/Paris")
    expect(screen.getByText(/only logged keys are counted/i)).toHaveTextContent("start at 06:00")
    expect(screen.getByText(/report limit was reached/i)).toBeInTheDocument()

    const row = screen.getByRole("row", { name: /\+12/ })
    const cells = within(row).getAllByRole("cell").map((cell) => cell.textContent)
    expect(cells.slice(0, 6)).toEqual(["+12", "9", "5", "5h 30m", "3", "21"])

    const missing = screen.getByRole("list", { name: "Missing dungeons" })
    expect(within(missing).getByText("The Dawnbreaker")).toBeInTheDocument()
    expect(within(missing).getByText("best +12")).toBeInTheDocument()
    expect(screen.getByText(/1 dungeon still to time at \+13/)).toBeInTheDocument()
  })

  it("explains when no resilience level has been reached yet", () => {
    render(
      <ResilienceView
        data={{
          ...data,
          resilience: null,
          levels: [],
          truncated: false,
          nextLevel: { level: 14, missing: [{ encounterId: 2, name: "The Dawnbreaker", bestTimedLevel: null }] },
        }}
      />,
    )

    expect(screen.getByText("No resilience yet")).toBeInTheDocument()
    expect(screen.getByText("never timed")).toBeInTheDocument()
    expect(screen.queryByText(/report limit was reached/i)).not.toBeInTheDocument()
  })

  it("highlights the dungeons with the lowest highest timed level", () => {
    render(<ResilienceView data={data} />)

    expect(screen.getByText("Highest timed level per dungeon")).toBeInTheDocument()
    const dungeons = screen.getByRole("list", { name: "Dungeons" })
    expect(within(dungeons).getByText("The Dawnbreaker").closest("li")).toHaveAttribute("data-lowest", "true")
    expect(within(dungeons).getByText("Ara-Kara").closest("li")).not.toHaveAttribute("data-lowest")
  })
})

describe("limitingDungeons", () => {
  it("picks never-timed dungeons first, and nothing when all are equal", () => {
    const dungeon = (encounterId: number, bestTimedLevel: number | null) => ({ encounterId, name: "", bestTimedLevel })
    expect([...limitingDungeons([dungeon(1, 12), dungeon(2, null), dungeon(3, null)])]).toEqual([2, 3])
    expect([...limitingDungeons([dungeon(1, 12), dungeon(2, 10), dungeon(3, 10)])]).toEqual([2, 3])
    expect(limitingDungeons([dungeon(1, 12), dungeon(2, 12)]).size).toBe(0)
  })
})
