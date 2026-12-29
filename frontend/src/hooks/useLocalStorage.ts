import { useEffect, useState } from "react"

/** Like useState, but the value survives page reloads. A tiny example of a custom hook. */
export function useLocalStorage<T extends object>(key: string, initialValue: T) {
  const [value, setValue] = useState<T>(() => {
    try {
      const stored = window.localStorage.getItem(key)
      return stored === null ? initialValue : ({ ...initialValue, ...JSON.parse(stored) } as T)
    } catch {
      return initialValue
    }
  })

  useEffect(() => {
    try {
      window.localStorage.setItem(key, JSON.stringify(value))
    } catch {
      // storage full or disabled: not critical
    }
  }, [key, value])

  return [value, setValue] as const
}
