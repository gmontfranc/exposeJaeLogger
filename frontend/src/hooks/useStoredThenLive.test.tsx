import type { ReactNode } from "react"
import { act, renderHook, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { describe, expect, it } from "vitest"
import { useStoredThenLive } from "@/hooks/useStoredThenLive"
import { ApiError, type FetchOptions } from "@/lib/api"

function deferred<T>() {
  let resolve!: (value: T) => void
  let reject!: (error: unknown) => void
  const promise = new Promise<T>((res, rej) => {
    resolve = res
    reject = rej
  })
  return { promise, resolve, reject }
}

function setup(fetcher: (options: FetchOptions) => Promise<string>) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  const wrapper = ({ children }: { children: ReactNode }) => (
    <QueryClientProvider client={client}>{children}</QueryClientProvider>
  )
  return renderHook(
    () => useStoredThenLive({ queryKey: ["test"], fetcher, enabled: true, staleTime: 0 }),
    { wrapper },
  )
}

describe("useStoredThenLive", () => {
  it("shows stored data first, then replaces it with the live answer", async () => {
    const live = deferred<string>()
    const { result } = setup((options) => (options.storedOnly ? Promise.resolve("stored") : live.promise))

    await waitFor(() => expect(result.current.data).toBe("stored"))
    expect(result.current.isRefreshing).toBe(true)

    await act(async () => live.resolve("live"))
    await waitFor(() => expect(result.current.data).toBe("live"))
    expect(result.current.isRefreshing).toBe(false)
  })

  it("keeps the stored data when Warcraft Logs fails, and only errors when nothing is stored", async () => {
    const rateLimited = new ApiError("Warcraft Logs rate limit reached", 429)
    const { result } = setup((options) =>
      options.storedOnly ? Promise.resolve("stored") : Promise.reject(rateLimited),
    )
    await waitFor(() => expect(result.current.refreshError).toBe(rateLimited))
    expect(result.current.data).toBe("stored")
    expect(result.current.isError).toBe(false)

    const nothingStored = setup((options) =>
      Promise.reject(options.storedOnly ? new ApiError("No stored data", 404) : rateLimited),
    )
    await waitFor(() => expect(nothingStored.result.current.isError).toBe(true))
    expect(nothingStored.result.current.error).toBe(rateLimited)
  })
})
