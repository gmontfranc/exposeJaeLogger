import { keepPreviousData, useQuery, type QueryKey } from "@tanstack/react-query"
import { ApiError, type FetchOptions } from "@/lib/api"

interface Options<T> {
  queryKey: QueryKey
  fetcher: (options: FetchOptions) => Promise<T>
  enabled: boolean
  staleTime: number
  /** Keep showing the previous result while a new query key loads (e.g. when only a filter changed). */
  keepPrevious?: boolean
}

export interface StoredThenLive<T> {
  /** The freshest data available: the live answer, else the stored one. */
  data: T | undefined
  /** Stored data shown while the live answer is on its way. */
  storedData: T | undefined
  /** The live answer, once it arrived (undefined while only stored data is known). */
  liveData: T | undefined
  isPending: boolean
  isError: boolean
  /** Only set when there is nothing at all to show. */
  error: Error | null
  /** The live request failed but stored data is shown: a soft warning. */
  refreshError: Error | null
  /** Data is shown and Warcraft Logs is being checked in the background. */
  isRefreshing: boolean
  isFetching: boolean
}

/**
 * "Stale-while-revalidate" with two queries:
 * 1. `storedOnly`: the backend answers from its database in milliseconds, without calling Warcraft Logs;
 * 2. the live request, which fetches whatever is new (and may take a few seconds, or hit the rate limit).
 * The stored answer is painted first and replaced by the live one as soon as it arrives.
 */
export function useStoredThenLive<T>({
  queryKey,
  fetcher,
  enabled,
  staleTime,
  keepPrevious = false,
}: Options<T>): StoredThenLive<T> {
  const live = useQuery({
    queryKey,
    queryFn: ({ signal }) => fetcher({ signal }),
    enabled,
    staleTime,
    placeholderData: keepPrevious ? keepPreviousData : undefined,
    // Don't retry "your input is wrong" errors (4xx), only transient ones.
    retry: (failureCount, error) => !(error instanceof ApiError && error.status < 500) && failureCount < 2,
  })
  // A placeholder is the previous key's data: for another character it must not hide this one's stored data.
  const liveData = live.isPlaceholderData ? undefined : live.data

  const stored = useQuery({
    queryKey: [...queryKey, "stored"],
    queryFn: ({ signal }) => fetcher({ signal, storedOnly: true }),
    // Pointless once the live answer is cached.
    enabled: enabled && liveData === undefined,
    staleTime: Infinity,
    // 404 "nothing stored yet" is expected for new characters: just wait for the live answer.
    retry: false,
  })

  const data = liveData ?? stored.data ?? live.data
  const liveError = live.isError ? live.error : null
  return {
    data,
    storedData: stored.data,
    liveData,
    isPending: data === undefined && liveError === null,
    isError: data === undefined && liveError !== null,
    error: data === undefined ? liveError : null,
    refreshError: data !== undefined ? liveError : null,
    isRefreshing: live.isFetching && data !== undefined,
    isFetching: live.isFetching,
  }
}
