import { useEffect, useState } from 'react'
import type { Destination } from './main'

export const photos: Record<string,string> = {
  'Đà Nẵng/Bãi biển Mỹ Khê':'/images/beach.jpg',
  'Đà Nẵng/Bảo tàng Điêu khắc Chăm':'/images/cham.jpg',
  'Đà Nẵng/Chợ Hàn':'/images/market.jpg',
}

export function useDestinations() {
  const [places, setPlaces] = useState<Destination[]>([])
  const [status, setStatus] = useState<'loading' | 'ready' | 'error'>('loading')
  const [attempt, setAttempt] = useState(0)
  useEffect(() => {
    const controller = new AbortController()
    async function load() {
      try {
        const response = await fetch('/api/destinations', { signal: controller.signal })
        if (!response.ok) throw new Error()
        const data = await response.json()
        if (!Array.isArray(data)) throw new Error()
        if (controller.signal.aborted) return
        setPlaces(data)
        setStatus('ready')
      } catch {
        if (!controller.signal.aborted) setStatus('error')
      }
    }
    void load()
    return () => controller.abort()
  }, [attempt])

  return { places, status, retry: () => { setStatus("loading"); setAttempt(n => n + 1) } }
}
