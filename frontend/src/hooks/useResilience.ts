import { fetchResilience, toRealmSlug, type CharacterParams, type ResilienceResponse } from "@/lib/api"
import { useStoredThenLive } from "@/hooks/useStoredThenLive"

/** The user's IANA time zone, so that "days played" follows their own clock. */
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
  return useStoredThenLive<ResilienceResponse>({
    queryKey: ["resilience", character, userTimeZone],
    fetcher: (options) => fetchResilience(character!, userTimeZone, options),
    enabled: enabled && character !== null,
    staleTime: 10 * 60 * 1000,
  })
}