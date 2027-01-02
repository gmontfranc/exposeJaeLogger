import { render, screen, within } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { describe, expect, it } from "vitest"
import { RunsTable } from "@/components/RunsTable"
import { makeRun } from "@/test/fixtures"

describe("RunsTable", () => {
  it("shows one compact row per run with key, dungeon, time, status, death count and log link", () => {
    const run = makeRun({ deaths: [{ time: "1:23", offsetMs: 83_000, killingBlow: "Shadow Bolt", abilityId: 1, afterTankDeath: null }] })
    render(<RunsTable runs={[run]} />)

    const row = screen.getByRole("row", { name: /Ara-Kara/ })
    expect(row).toHaveTextContent("+12")
    expect(row).toHaveTextContent("30:00")
    expect(row).toHaveTextContent("Timed ++")
    expect(within(row).getByRole("link", { name: /view log/i })).toHaveAttribute("href", run.url)
    // Deaths stay collapsed until the row is opened.
    expect(screen.queryByRole("list", { name: "Deaths" })).not.toBeInTheDocument()
  })

  it("expands a row to list each death with its time and killing blow", async () => {
    const user = userEvent.setup()
    render(
      <RunsTable
        runs={[
          makeRun({
            deaths: [
              { time: "1:23", offsetMs: 83_000, killingBlow: "Shadow Bolt", abilityId: 12345, afterTankDeath: null },
              { time: "3:20", offsetMs: 200_000, killingBlow: "unknown", abilityId: null, afterTankDeath: null },
            ],
          }),
        ]}
      />,
    )

    const toggle = screen.getByRole("button", { name: /show deaths/i })
    await user.click(toggle)

    expect(toggle).toHaveAttribute("aria-expanded", "true")
    const items = within(screen.getByRole("list", { name: "Deaths" })).getAllByRole("listitem")
    expect(items).toHaveLength(2)
    expect(items[0]).toHaveTextContent("1:23")
    expect(within(items[0]).getByRole("link", { name: "Shadow Bolt" })).toHaveAttribute(
      "href",
      "https://www.wowhead.com/spell=12345",
    )
    expect(items[1]).toHaveTextContent("unknown")

    await user.click(screen.getByRole("button", { name: /hide deaths/i }))
    expect(screen.queryByRole("list", { name: "Deaths" })).not.toBeInTheDocument()
  })

  it('says "No deaths" when a clean run is expanded', async () => {
    const user = userEvent.setup()
    render(<RunsTable runs={[makeRun()]} />)

    await user.click(screen.getByRole("button", { name: /show deaths/i }))

    expect(screen.getByText("No deaths")).toBeInTheDocument()
  })

  it("paginates long lists instead of rendering every run", async () => {
    const user = userEvent.setup()
    const runs = Array.from({ length: 23 }, (_, i) => makeRun({ fightId: i + 1, dungeon: `Dungeon ${i + 1}` }))
    render(<RunsTable runs={runs} pageSize={10} />)

    expect(screen.getAllByRole("button", { name: /show deaths/i })).toHaveLength(10)
    expect(screen.getByText("1–10 of 23 runs")).toBeInTheDocument()
    expect(screen.getByRole("button", { name: "Previous page" })).toBeDisabled()

    await user.click(screen.getByRole("button", { name: "Next page" }))
    await user.click(screen.getByRole("button", { name: "Next page" }))

    expect(screen.getByText("21–23 of 23 runs")).toBeInTheDocument()
    expect(screen.getByText("Dungeon 23")).toBeInTheDocument()
    expect(screen.queryByText("Dungeon 1")).not.toBeInTheDocument()
    expect(screen.getByRole("button", { name: "Next page" })).toBeDisabled()
  })
})
