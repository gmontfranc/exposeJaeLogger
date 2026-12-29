import type { Run } from "@/lib/api"

export function makeRun(overrides: Partial<Run> = {}): Run {
  const fightId = overrides.fightId ?? 7
  return {
    reportCode: "abc123",
    fightId,
    dungeon: "Ara-Kara, City of Echoes",
    keyLevel: 12,
    startedAt: Date.UTC(2026, 0, 15, 20, 30),
    durationMs: 1_800_000,
    status: "TIMED",
    upgrades: 2,
    url: `https://www.warcraftlogs.com/reports/abc123?fight=${fightId}`,
    deaths: [],
    ...overrides,
  }
}
