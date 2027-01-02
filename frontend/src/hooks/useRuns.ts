import { keepPreviousData, useQuery } from "@tanstack/react-query"
import { ApiError, fetchRuns, type SearchParams } from "@/lib/api"

/**
 * Server state lives in TanStack Query, not in useState: it handles loading/error states,
 * caching per query key, request cancellation (signal) and retries for us.
 */
export function useRuns(params: SearchParams | null, enabled = true) {
  return useQuery({
    queryKey: ["runs", params],
    queryFn: ({ signal }) => fetchRuns(params!, signal),
    enabled: enabled && params !== null,
    staleTime: 5 * 60 * 1000,
    placeholderData: keepPreviousData,
    // Don't retry "your input is wrong" errors (4xx), only transient ones.
    retry: (failureCount, error) =>
      !(error instanceof ApiError && error.status < 500) && failureCount < 2,
  })
}
