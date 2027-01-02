import { useState, type ReactNode } from "react"
import { Mountain, Skull, TriangleAlert } from "lucide-react"
import { ResilienceView } from "@/components/ResilienceView"
import { RunsResults } from "@/components/RunsResults"
import { SearchForm } from "@/components/SearchForm"
import { Card, CardContent } from "@/components/ui/card"
import { Skeleton } from "@/components/ui/skeleton"
import { Tabs, tabPanelProps } from "@/components/ui/tabs"
import { useResilience } from "@/hooks/useResilience"
import { useRuns } from "@/hooks/useRuns"
import type { SearchParams } from "@/lib/api"

type Tab = "deaths" | "resilience"

const TABS = [
  {
    value: "deaths",
    label: (
      <>
        <Skull aria-hidden /> Deaths
      </>
    ),
  },
  {
    value: "resilience",
    label: (
      <>
        <Mountain aria-hidden /> Resilience
      </>
    ),
  },
] satisfies { value: Tab; label: ReactNode }[]

export default function App() {
  const [params, setParams] = useState<SearchParams | null>(null)
  const [tab, setTab] = useState<Tab>("deaths")
  // Each query only runs while its tab is open; TanStack Query keeps the other tab's data cached.
  const runsQuery = useRuns(params, tab === "deaths")
  const resilienceQuery = useResilience(params, tab === "resilience")
  const isLoading = tab === "deaths" ? runsQuery.isFetching : resilienceQuery.isFetching

  return (
    <div className="min-h-screen bg-[radial-gradient(ellipse_at_top,_var(--color-muted)_0%,_transparent_60%)]">
      <main className="mx-auto grid max-w-5xl gap-8 px-4 py-10">
        <header className="grid gap-2">
          <h1 className="flex items-center gap-3 text-3xl font-bold tracking-tight">
            <Skull className="size-8 text-primary" aria-hidden /> M+ Death Tracker
          </h1>
          <p className="text-muted-foreground">
            See where and how a character died in their recent Mythic+ keys, straight from Warcraft Logs.
          </p>
        </header>

        <Card>
          <CardContent className="pt-5">
            <SearchForm onSearch={setParams} isLoading={isLoading} />
          </CardContent>
        </Card>

        <div className="grid gap-6">
          <Tabs label="View" items={TABS} value={tab} onChange={setTab} idPrefix="main" />
          <div {...tabPanelProps("main", tab)} className="focus-visible:outline-none">
            {params === null ? (
              <p className="py-12 text-center text-muted-foreground">
                {tab === "deaths"
                  ? "Enter a character to see their deaths in recent Mythic+ runs."
                  : "Enter a character to see how much effort each resilience level took this season."}
              </p>
            ) : tab === "deaths" ? (
              <QueryState query={runsQuery}>
                {(data) =>
                  data.runs.length === 0 ? (
                    <p className="py-12 text-center text-muted-foreground">
                      No Mythic+ runs at +{params.minKeyLevel} or higher in the last {params.limit} reports.
                    </p>
                  ) : (
                    <RunsResults data={data} />
                  )
                }
              </QueryState>
            ) : (
              <QueryState query={resilienceQuery} loadingHint="Scanning the whole season, the first time can take a while…">
                {(data) => <ResilienceView data={data} />}
              </QueryState>
            )}
          </div>
        </div>
      </main>
    </div>
  )
}

interface QueryLike<T> {
  isPending: boolean
  isError: boolean
  error: Error | null
  data: T | undefined
}

function QueryState<T>({
  query,
  loadingHint,
  children,
}: {
  query: QueryLike<T>
  loadingHint?: string
  children: (data: T) => ReactNode
}) {
  if (query.isError) {
    return (
      <Card className="border-destructive/50">
        <CardContent className="flex items-center gap-3 pt-5 text-destructive">
          <TriangleAlert className="size-5 shrink-0" />
          <span>{query.error?.message}</span>
        </CardContent>
      </Card>
    )
  }

  if (query.isPending || query.data === undefined) {
    return (
      <div className="grid gap-2" aria-label="Loading">
        {loadingHint && <p className="text-sm text-muted-foreground">{loadingHint}</p>}
        <Skeleton className="h-20 w-full" />
        {Array.from({ length: 6 }, (_, i) => (
          <Skeleton key={i} className="h-10 w-full" />
        ))}
      </div>
    )
  }

  return children(query.data)
}