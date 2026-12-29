import { render, screen } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { describe, expect, it, vi } from "vitest"
import { SearchForm } from "@/components/SearchForm"

describe("SearchForm", () => {
  it("submits the entered values with sensible defaults", async () => {
    const user = userEvent.setup()
    const onSearch = vi.fn()
    render(<SearchForm onSearch={onSearch} />)

    await user.type(screen.getByLabelText("Character"), "  Jae ")
    await user.type(screen.getByLabelText("Realm"), "Tarren Mill")
    await user.selectOptions(screen.getByLabelText("Region"), "us")
    await user.click(screen.getByRole("button", { name: /search/i }))

    expect(onSearch).toHaveBeenCalledWith({
      name: "Jae",
      realm: "Tarren Mill",
      region: "us",
      minKeyLevel: 10,
      limit: 10,
    })
  })
})
