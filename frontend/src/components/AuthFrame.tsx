import { Wallet } from 'lucide-react'
import type { ReactNode } from 'react'

export const authInput = 'mt-1 w-full rounded-lg border border-slate-300 bg-white px-3 py-2.5 text-slate-950 focus:border-brand focus:outline-2 focus:outline-offset-1 focus:outline-brand'
export const authButton = 'w-full rounded-lg bg-brand px-4 py-2.5 font-semibold text-white transition hover:brightness-110 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand disabled:opacity-50'
export const authLink = 'font-semibold text-brand underline-offset-4 hover:underline focus-visible:underline'

export function AuthFrame({ title, description, children }: {
  title: string
  description?: ReactNode
  children: ReactNode
}) {
  return (
    <main className="grid min-h-screen place-items-center bg-paper bg-[radial-gradient(ellipse_at_top,_#dce9ff,_transparent_60%)] p-4 sm:p-8">
      <section className="w-full max-w-md rounded-3xl border border-slate-200 bg-white p-6 shadow-xl shadow-slate-900/5 sm:p-8">
        <div className="mb-5 flex items-center gap-2 font-semibold text-slate-900">
          <span className="rounded-lg bg-brand p-2 text-white"><Wallet size={18} aria-hidden="true" /></span>
          FinStack
        </div>
        <h1 className="text-2xl font-bold tracking-tight text-slate-950 sm:text-3xl">{title}</h1>
        {description && <p className="mt-2 break-words text-sm leading-relaxed text-slate-600">{description}</p>}
        {children}
      </section>
    </main>
  )
}
