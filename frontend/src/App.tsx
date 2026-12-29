import { useState } from "react"
import { Skull, TriangleAlert } from "lucide-react"
import { KillingBlowChart } from "@/components/KillingBlowChart"
import { RunCard } from "@/components/RunCard"
import { RunsSummary } from "@/components/RunsSummary"
import { SearchForm } from "@/components/SearchForm"
import { Card, CardContent } from "@/components/ui/card"
import { Skeleton } from "@/components/ui/skeleton"
import { useRuns } from "@/hooks/useRuns"
import type { SearchParams } from "@/lib/api"

export default function App() {
  const [params, setParams] = useState<SearchParams | null>(null)
  const runsQuery = useRuns(params)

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
            <SearchForm onSearch={setParams} isLoading={runsQuery.isFetching} />
          </CardContent>
        </Card>

        <Results params={params} query={runsQuery} />
      </main>
    </div>
  )
}

function Results({ params, query }: { params: SearchParams | null; query: ReturnType<typeof useRuns> }) {
  if (params === null) {
    return (
      <p className="py-12 text-center text-muted-foreground">
        Enter a character to see their deaths in recent Mythic+ runs.
      </p>
    )
  }

  if (query.isPending) {
    return (
      <div className="grid gap-4" aria-label="Loading">
        {Array.from({ length: 3 }, (_, i) => (
          <Skeleton key={i} className="h-32 w-full" />
        ))}
      </div>
    )
  }

  if (query.isError) {
    return (
      <Card className="border-destructive/50">
        <CardContent className="flex items-center gap-3 pt-5 text-destructive">
          <TriangleAlert className="size-5 shrink-0" />
          <span>{query.error.message}</span>
        </CardContent>
      </Card>
    )
  }

  const { runs } = query.data
  if (runs.length === 0) {
    return (
      <p className="py-12 text-center text-muted-foreground">
        No Mythic+ runs at +{params.minKeyLevel} or higher in the last {params.limit} reports.
      </p>
    )
  }

  return (
    <div className="grid gap-6">
      <RunsSummary runs={runs} />
      <KillingBlowChart runs={runs} />
      <section className="grid gap-4" aria-label="Runs">
        {runs.map((run) => (
          <RunCard key={`${run.reportCode}-${run.fightId}`} run={run} />
        ))}
      </section>
    </div>
  )
}
