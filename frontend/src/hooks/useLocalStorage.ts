import { useEffect, useState } from "react"

/** Like useState, but the value survives page reloads. A tiny example of a custom hook. */
export function useLocalStorage<T extends object>(key: string, initialValue: T) {
  const [value, setValue] = useState<T>(() => {
    try {
      const stored = window.localStorage.getItem(key)
      if (stored === null) return initialValue
      const parsed: unknown = JSON.parse(stored)
      // Arrays are taken as stored; objects are merged so fields added in a later version get their default.
      if (Array.isArray(initialValue)) return (Array.isArray(parsed) ? parsed : initialValue) as T
      return { ...initialValue, ...(parsed as object) } as T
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
