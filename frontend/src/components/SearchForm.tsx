import { type Dispatch, type FormEvent, type ReactNode, type SetStateAction } from "react"
import { LoaderCircle, Search } from "lucide-react"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { REGIONS, type Region, type SearchParams } from "@/lib/api"

export const SEARCH_DEFAULTS: SearchParams = { name: "", realm: "", region: "eu", minKeyLevel: 10, limit: 10 }

interface SearchFormProps {
  /** The form values. The state lives in the parent ("lifting state up") so other components can fill the form. */
  form: SearchParams
  onFormChange: Dispatch<SetStateAction<SearchParams>>
  onSearch: (params: SearchParams) => void
  isLoading?: boolean
}

// Controlled form: React state is the single source of truth for every input value.
export function SearchForm({ form, onFormChange: setForm, onSearch, isLoading = false }: SearchFormProps) {
  const update = <K extends keyof SearchParams>(key: K, value: SearchParams[K]) =>
    setForm((previous) => ({ ...previous, [key]: value }))

  const handleSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    onSearch({ ...form, name: form.name.trim(), realm: form.realm.trim() })
  }

  return (
    <form onSubmit={handleSubmit} className="grid gap-4 sm:grid-cols-2 lg:grid-cols-[2fr_2fr_1fr_1fr_1fr_auto] lg:items-end">
      <Field id="name" label="Character">
        <Input
          id="name"
          required
          placeholder="Jae"
          autoComplete="off"
          value={form.name}
          onChange={(e) => update("name", e.target.value)}
        />
      </Field>
      <Field id="realm" label="Realm">
        <Input
          id="realm"
          required
          placeholder="Tarren Mill"
          value={form.realm}
          onChange={(e) => update("realm", e.target.value)}
        />
      </Field>
      <Field id="region" label="Region">
        <select
          id="region"
          value={form.region}
          onChange={(e) => update("region", e.target.value as Region)}
          className="flex h-10 w-full rounded-md border border-input bg-transparent px-3 text-sm uppercase focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
        >
          {REGIONS.map((region) => (
            <option key={region} value={region} className="bg-card">
              {region.toUpperCase()}
            </option>
          ))}
        </select>
      </Field>
      <Field id="minKeyLevel" label="Min key">
        <Input
          id="minKeyLevel"
          type="number"
          min={2}
          max={40}
          value={form.minKeyLevel}
          onChange={(e) => update("minKeyLevel", e.target.valueAsNumber)}
        />
      </Field>
      <Field id="limit" label="Reports">
        <Input
          id="limit"
          type="number"
          min={1}
          max={25}
          value={form.limit}
          onChange={(e) => update("limit", e.target.valueAsNumber)}
        />
      </Field>
      <Button type="submit" size="lg" disabled={isLoading} className="sm:col-span-2 lg:col-span-1">
        {isLoading ? <LoaderCircle className="animate-spin" /> : <Search />}
        Search
      </Button>
    </form>
  )
}

function Field({ id, label, children }: { id: string; label: string; children: ReactNode }) {
  return (
    <div className="grid gap-2">
      <Label htmlFor={id}>{label}</Label>
      {children}
    </div>
  )
}
