import { useQuery } from "@tanstack/react-query"
import { ApiError, fetchResilience, toRealmSlug, type CharacterParams } from "@/lib/api"

/** The user's IANA time zone, so that "days played" follows their own midnight. */
export const userTimeZone = Intl.DateTimeFormat().resolvedOptions().timeZone || "UTC"

/**
 * Only runs while `enabled` (i.e. while the Resilience tab is open): the season scan is the most expensive
 * request we make, so we don't fire it for users who never look at that tab.
 */
export function useResilience(params: CharacterParams | null, enabled: boolean) {
  // Only the character matters here (not minKeyLevel/limit), so changing those doesn't refetch resilience.
  const character = params && {
    name: params.name.trim().toLowerCase(),
    realm: toRealmSlug(params.realm),
    region: params.region,
  }
  return useQuery({
    queryKey: ["resilience", character, userTimeZone],
    queryFn: ({ signal }) => fetchResilience(character!, userTimeZone, signal),
    enabled: enabled && character !== null,
    staleTime: 10 * 60 * 1000,
    retry: (failureCount, error) =>
      !(error instanceof ApiError && error.status < 500) && failureCount < 2,
  })
}