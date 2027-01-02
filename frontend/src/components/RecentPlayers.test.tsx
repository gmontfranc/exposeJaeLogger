import { render, screen } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { describe, expect, it, vi } from "vitest"
import { addRecentPlayer, MAX_RECENT_PLAYERS, RecentPlayers } from "@/components/RecentPlayers"
import type { CharacterParams } from "@/lib/api"

const jae: CharacterParams = { name: "Jae", realm: "Tarren Mill", region: "eu" }
const other: CharacterParams = { name: "Other", realm: "Draenor", region: "eu" }

describe("addRecentPlayer", () => {
  it("puts the player first without duplicates, ignoring case and realm spelling", () => {
    const players = addRecentPlayer([other, jae], { name: " jae ", realm: "tarren-mill", region: "eu" })
    expect(players).toEqual([{ name: "jae", realm: "tarren-mill", region: "eu" }, other])
  })

  it("keeps only the most recent players", () => {
    let players: CharacterParams[] = []
    for (let i = 0; i < MAX_RECENT_PLAYERS + 3; i++) players = addRecentPlayer(players, { ...jae, name: `P${i}` })
    expect(players).toHaveLength(MAX_RECENT_PLAYERS)
    expect(players[0].name).toBe(`P${MAX_RECENT_PLAYERS + 2}`)
  })
})

describe("RecentPlayers", () => {
  it("selects a player on click and removes one with its button", async () => {
    const user = userEvent.setup()
    const onSelect = vi.fn()
    const onRemove = vi.fn()
    render(<RecentPlayers players={[jae, other]} current={jae} onSelect={onSelect} onRemove={onRemove} />)

    await user.click(screen.getByRole("button", { name: /^Other/ }))
    expect(onSelect).toHaveBeenCalledWith(other)
    expect(screen.getByRole("button", { name: /^Jae/ })).toHaveAttribute("aria-current", "true")

    await user.click(screen.getByRole("button", { name: /remove jae/i }))
    expect(onRemove).toHaveBeenCalledWith(jae)
  })
})