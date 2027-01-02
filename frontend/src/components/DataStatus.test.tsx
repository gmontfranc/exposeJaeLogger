import { render, screen } from "@testing-library/react"
import { describe, expect, it } from "vitest"
import { DataStatus } from "@/components/DataStatus"
import { formatCountdown } from "@/components/ApiBudget"

describe("DataStatus", () => {
  it("explains that stored data is shown when Warcraft Logs is rate limited", () => {
    render(
      <DataStatus
        notice={{ reason: "RATE_LIMITED", message: "Warcraft Logs rate limit reached.", skippedReports: 2, skippedRuns: 1 }}
        isRefreshing={false}
        refreshError={null}
      />,
    )
    expect(screen.getByRole("status")).toHaveTextContent(
      "Warcraft Logs rate limit reached. Not loaded yet: 2 reports and 1 run.",
    )
  })

  it("shows a discreet indicator while checking for new reports, and nothing for fresh data", () => {
    const { rerender } = render(<DataStatus notice={null} isRefreshing refreshError={null} />)
    expect(screen.getByRole("status")).toHaveTextContent(/checking warcraft logs/i)

    rerender(<DataStatus notice={null} isRefreshing={false} refreshError={null} />)
    expect(screen.queryByRole("status")).not.toBeInTheDocument()
  })
})

describe("formatCountdown", () => {
  it("formats minutes and seconds", () => {
    expect(formatCountdown(0)).toBe("0:00")
    expect(formatCountdown(754_200)).toBe("12:35")
  })
})