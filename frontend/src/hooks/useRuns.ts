import { fetchRuns, type RunsResponse, type SearchParams } from "@/lib/api"
import { useStoredThenLive } from "@/hooks/useStoredThenLive"

/**
 * Server state lives in TanStack Query, not in useState: it handles loading/error states,
 * caching per query key, request cancellation (signal) and retries for us.
 * Stored data is shown first, then replaced by the live answer (see useStoredThenLive).
 */
export function useRuns(params: SearchParams | null, enabled = true) {
  return useStoredThenLive<RunsResponse>({
    queryKey: ["runs", params],
    fetcher: (options) => fetchRuns(params!, options),
    enabled: enabled && params !== null,
    staleTime: 5 * 60 * 1000,
    keepPrevious: true,
  })
}