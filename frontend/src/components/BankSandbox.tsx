import { useEffect, useRef, useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Landmark } from 'lucide-react'
import { api, message } from '../lib/api'
import type { TransactionResponse } from '../types/transaction'

const enabled = import.meta.env.VITE_BANK_SANDBOX_ENABLED === 'true'
const key = ['bank-sandbox']
const refreshKeys = ['accounts', 'transactions', 'dashboard-summary', 'dashboard-analytics',
  'budgets', 'budget-progress', 'alerts', 'fraud-assessments', 'fraud-summary']

type Snapshot = {
  accountId: string | null
  lastSyncedAt: string | null
  latest: TransactionResponse | null
  retryAt: string | null
  postedBalance: number | null
  pendingDebits: number | null
}

function useSnapshot(interval?: number) {
  return useQuery({
    queryKey: key,
    queryFn: () => api.get<Snapshot>('/api/v1/bank-sandbox').then(r => r.data),
    enabled,
    refetchInterval: interval ? query => query.state.data?.accountId ? interval : false : false,
  })
}

function refreshBankViews(client: ReturnType<typeof useQueryClient>) {
  refreshKeys.forEach(name => void client.invalidateQueries({ queryKey: [name] }))
}

export function BankSyncRefresh() {
  const [streaming, setStreaming] = useState(false)
  const { data } = useSnapshot(streaming ? 30000 : 2000)
  const client = useQueryClient()
  const accountId = data?.accountId
  const version = data?.lastSyncedAt

  useEffect(() => {
    if (version) refreshBankViews(client)
  }, [client, version])

  useEffect(() => {
    if (!accountId) return
    const abort = new AbortController()
    let retry: number | undefined

    async function listen() {
      const token = localStorage.getItem('finstack_token')
      if (!token) return
      let delay = 2000
      try {
        const base = api.defaults.baseURL?.replace(/\/$/, '') ?? ''
        const response = await fetch(`${base}/api/v1/bank-sandbox/events`, {
          headers: { Authorization: `Bearer ${token}`, Accept: 'text/event-stream' },
          signal: abort.signal,
        })
        if (!response.ok || !response.body || !response.headers.get('content-type')?.includes('text/event-stream')) {
          delay = 30000
          await response.body?.cancel()
          return
        }

        const reader = response.body.pipeThrough(new TextDecoderStream()).getReader()
        let buffer = ''
        try {
          while (!abort.signal.aborted) {
            const { value, done } = await reader.read()
            if (done || abort.signal.aborted) break
            buffer += value
            const events = buffer.split('\n\n')
            buffer = events.pop() ?? ''
            if (events.some(event => event.startsWith('event:bank-change\n'))) {
              setStreaming(true)
              void client.invalidateQueries({ queryKey: key })
              refreshBankViews(client)
            }
          }
        } finally {
          await reader.cancel().catch(() => undefined)
          reader.releaseLock()
        }
      } catch {
        // Snapshot polling covers temporary connection failures.
      } finally {
        if (!abort.signal.aborted) {
          setStreaming(false)
          retry = window.setTimeout(() => void listen(), delay)
        }
      }
    }

    void listen()
    return () => {
      abort.abort()
      window.clearTimeout(retry)
    }
  }, [accountId, client])
  return null
}

export function BankSandbox() {
  const snapshot = useSnapshot()
  const client = useQueryClient()
  const request = useRef<string | null>(null)
  const reconnect = () => client.invalidateQueries({ queryKey: key })
  const connect = useMutation({
    mutationFn: () => api.post('/api/v1/bank-sandbox/connection'),
    onSuccess: reconnect,
  })
  const purchase = useMutation({
    mutationFn: () => {
      request.current ??= crypto.randomUUID()
      return api.post(`/api/v1/bank-sandbox/purchases/${request.current}`)
    },
    onSuccess: async () => {
      request.current = null
      await reconnect()
    },
  })

  if (!enabled) return null
  const connected = Boolean(snapshot.data?.accountId)
  const error = snapshot.error ?? connect.error ?? purchase.error
  const latest = snapshot.data?.latest
  const postedBalance = snapshot.data?.postedBalance
  const pendingDebits = snapshot.data?.pendingDebits
  const formatBalance = (amount: number) => new Intl.NumberFormat('en-IN', {
    style: 'currency', currency: 'INR',
  }).format(amount)
  return <section className="mb-5 rounded-2xl border border-emerald-200 bg-emerald-50/60 p-5">
    <div className="flex flex-wrap items-start justify-between gap-4">
      <div>
        <h3 className="flex items-center gap-2 text-lg font-semibold"><Landmark size={19} aria-hidden="true" /> Bank sync sandbox</h3>
        <p className="mt-1 text-sm text-slate-700">Use a test profile. Simulated transactions appear in that profile’s balances, activity and budgets.</p>
      </div>
      {snapshot.isSuccess && <button type="button"
        className="rounded-lg bg-brand px-4 py-2.5 text-sm font-semibold text-white disabled:opacity-50"
        disabled={connect.isPending || purchase.isPending || latest?.status === 'PENDING'}
        onClick={() => connected ? purchase.mutate() : connect.mutate()}>
        {connected ? 'Simulate ₹1,200 purchase' : 'Connect test account'}
      </button>}
    </div>
    {snapshot.isPending && <p className="mt-3 text-sm text-slate-600" role="status">Checking connection…</p>}
    {connected && <div className="mt-4 flex flex-wrap gap-x-5 gap-y-1 border-t border-emerald-200 pt-3 text-sm text-slate-700" aria-live="polite">
      <span className="font-semibold">Test account connected</span>
      {snapshot.data?.lastSyncedAt && <span>Last synced {new Date(snapshot.data.lastSyncedAt).toLocaleTimeString()}</span>}
      {snapshot.data?.retryAt && <span>Sync delayed. Next retry {new Date(snapshot.data.retryAt).toLocaleTimeString()}.</span>}
      {postedBalance != null && pendingDebits != null && <>
        <span>Posted balance <strong>{formatBalance(postedBalance)}</strong></span>
        <span>Pending purchases <strong>{formatBalance(pendingDebits)}</strong></span>
        <span>Estimated available <strong>{formatBalance(postedBalance - pendingDebits)}</strong></span>
      </>}
      {latest && <span>Latest purchase: <strong>{latest.status === 'COMPLETED' ? 'Posted' : 'Pending'}</strong></span>}
    </div>}
    {error && <p className="mt-3 text-sm text-rose-700" role="alert">{message(error)}</p>}
  </section>
}
