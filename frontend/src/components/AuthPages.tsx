import { useState, type ReactNode } from 'react'
import { Eye, EyeOff } from 'lucide-react'
import { isAxiosError } from 'axios'
import { zodResolver } from '@hookform/resolvers/zod'
import { useForm, useWatch, type UseFormRegisterReturn } from 'react-hook-form'
import { z } from 'zod'
import { Link, useLocation, useNavigate, useSearchParams } from 'react-router-dom'
import { api, message } from '../lib/api'
import { useAuth } from '../app/AuthContext'
import type { AuthResponse } from '../types/api'
import { AuthFrame, authButton, authInput, authLink } from './AuthFrame'

const email = z.string().trim().min(1, 'Email is required.').email('Enter a valid email address.').max(255)
const passwordRules = [
  ['8–72 characters', (value: string) => value.length >= 8 && value.length <= 72],
  ['Uppercase letter', (value: string) => /[A-Z]/.test(value)],
  ['Lowercase letter', (value: string) => /[a-z]/.test(value)],
  ['Number', (value: string) => /\d/.test(value)],
  ['Special character', (value: string) => /[^A-Za-z0-9]/.test(value)],
] as const
const credentials = z.object({ email, password: z.string().min(1, 'Password is required.').max(72) })
const authFields = credentials.extend({
  firstName: z.string().trim().max(100),
  lastName: z.string().trim().max(100),
  confirmPassword: z.string(),
})
const registration = authFields.superRefine((value, context) => {
  if (!value.firstName) context.addIssue({ code: 'custom', path: ['firstName'], message: 'First name is required.' })
  if (!value.lastName) context.addIssue({ code: 'custom', path: ['lastName'], message: 'Last name is required.' })
  if (!passwordRules.every(([, test]) => test(value.password))) {
    context.addIssue({ code: 'custom', path: ['password'], message: 'Meet all password requirements below.' })
  }
  if (value.password !== value.confirmPassword) {
    context.addIssue({ code: 'custom', path: ['confirmPassword'], message: 'Passwords do not match.' })
  }
})
const resendSchema = z.object({ email })

export function EnhancedAuthPage({ register = false }: { register?: boolean }) {
  const navigate = useNavigate()
  const { state } = useLocation()
  const { login, logout } = useAuth()
  const form = useForm<z.infer<typeof registration>>({
    resolver: zodResolver(register ? registration : authFields),
    defaultValues: { firstName: '', lastName: '', email: state?.email ?? '', password: '', confirmPassword: '' },
  })
  const { errors, isSubmitting } = form.formState
  const password = useWatch({ control: form.control, name: 'password' }) ?? ''
  const submit = form.handleSubmit(async (values) => {
    const pending = () => {
      logout()
      navigate('/verification-pending', { state: { email: values.email }, replace: true })
    }
    try {
      if (register) {
        const { firstName, lastName, email, password } = values
        await api.post('/api/v1/auth/register', { firstName, lastName, email, password })
        pending()
        return
      }
      const response = await api.post<AuthResponse>('/api/v1/auth/login', { email: values.email, password: values.password })
      login(response.data)
      navigate('/dashboard', { replace: true })
    } catch (error) {
      if (!register && isAxiosError(error) && error.response?.data?.code === 'EMAIL_VERIFICATION_REQUIRED') {
        pending()
        return
      }
      form.setError('root', { message: message(error) })
    }
  })

  return (
    <AuthFrame title={register ? 'Create your account' : 'Sign in'} description={register
      ? 'Use an email address you can access. You’ll verify it before signing in.'
      : 'Sign in to your finance workspace.'}>
      <form onSubmit={submit} className="mt-6 space-y-4">
        {register && <div className="grid gap-3 sm:grid-cols-2">
          <Field label="First name" htmlFor="firstName" error={errors.firstName?.message}>
            <input id="firstName" autoComplete="given-name" {...form.register('firstName')} className={authInput} />
          </Field>
          <Field label="Last name" htmlFor="lastName" error={errors.lastName?.message}>
            <input id="lastName" autoComplete="family-name" {...form.register('lastName')} className={authInput} />
          </Field>
        </div>}
        <Field label="Email" htmlFor="email" error={errors.email?.message}>
          <input id="email" type="email" autoComplete="email" {...form.register('email')} className={authInput} />
        </Field>
        <Field label="Password" htmlFor="password" error={errors.password?.message}>
          <PasswordInput id="password" autoComplete={register ? 'new-password' : 'current-password'} binding={form.register('password')} />
        </Field>
        {register ? <>
          <ul className="grid grid-cols-2 gap-1.5 text-xs text-slate-600" aria-label="Password requirements">
            {passwordRules.map(([label, test]) => <li key={label} className={test(password) ? 'text-emerald-700' : ''}>
              {test(password) ? '✓' : '○'} {label}
            </li>)}
          </ul>
          <Field label="Confirm password" htmlFor="confirmPassword" error={errors.confirmPassword?.message}>
            <PasswordInput id="confirmPassword" autoComplete="new-password" binding={form.register('confirmPassword')} />
          </Field>
        </> : <div className="text-right text-sm"><Link to="/forgot-password" className={authLink}>Forgot password?</Link></div>}
        {errors.root && <Feedback error>{errors.root.message}</Feedback>}
        <button disabled={isSubmitting} className={authButton}>
          {isSubmitting ? (register ? 'Creating account…' : 'Signing in…') : (register ? 'Create account' : 'Sign in')}
        </button>
      </form>
      <p className="mt-5 text-center text-sm text-slate-600">
        {register ? 'Already have an account? ' : 'New to FinStack? '}
        <Link to={register ? '/login' : '/register'} className={authLink}>{register ? 'Sign in' : 'Create an account'}</Link>
      </p>
    </AuthFrame>
  )
}

export function PasswordInput({ id, autoComplete, binding }: { id: string; autoComplete: string; binding: UseFormRegisterReturn }) {
  const [visible, setVisible] = useState(false)
  return <div className="relative">
    <input id={id} type={visible ? 'text' : 'password'} autoComplete={autoComplete} {...binding} className={authInput + ' pr-12'} />
    <button type="button" onClick={() => setVisible(!visible)} aria-label={visible ? 'Hide password' : 'Show password'} aria-pressed={visible}
      aria-controls={id} className="absolute inset-y-1 right-0 rounded-lg px-3 text-slate-600">
      {visible ? <EyeOff size={18} aria-hidden="true" /> : <Eye size={18} aria-hidden="true" />}
    </button>
  </div>
}

function Field({ label, htmlFor, children, error }: {
  label: string; htmlFor: string; children: ReactNode; error?: string
}) {
  return <div>
    <label htmlFor={htmlFor} className="block text-sm font-medium text-slate-800">{label}</label>
    {children}
    {error && <p className="mt-1 text-sm text-rose-700" role="alert">{error}</p>}
  </div>
}

function Feedback({ children, error = false }: { children: ReactNode; error?: boolean }) {
  return <p role={error ? 'alert' : 'status'} className={'rounded-lg p-3 text-sm ' +
    (error ? 'bg-rose-50 text-rose-800' : 'bg-emerald-50 text-emerald-800')}>{children}</p>
}

export function VerificationPending() {
  const { state } = useLocation()
  const form = useForm<z.infer<typeof resendSchema>>({
    resolver: zodResolver(resendSchema), defaultValues: { email: state?.email ?? '' },
  })
  const [sent, setSent] = useState(false)
  const submit = form.handleSubmit(async ({ email }) => {
    try {
      await api.post('/api/v1/auth/resend-verification', { email })
      setSent(true)
    } catch (error) {
      form.setError('root', { message: message(error) })
    }
  })

  return <AuthFrame title="Check your email" description="Open the verification link in your inbox to activate sign-in. Check spam or request a fresh link below.">
    <form onSubmit={submit} className="mt-6 space-y-4">
      <Field label="Email" htmlFor="resend-email" error={form.formState.errors.email?.message}>
        <input id="resend-email" type="email" autoComplete="email" className={authInput} {...form.register('email')}
          onInput={() => setSent(false)} />
      </Field>
      {sent && <Feedback>If this address still needs verification, look for a new email shortly.</Feedback>}
      {form.formState.errors.root && <Feedback error>{form.formState.errors.root.message}</Feedback>}
      <button className={authButton} disabled={form.formState.isSubmitting || sent}>
        {form.formState.isSubmitting ? 'Sending…' : 'Resend verification link'}
      </button>
    </form>
    <Link to="/login" className={authLink + ' mt-5 block text-center text-sm'}>Back to sign in</Link>
  </AuthFrame>
}

export function VerifyEmailPage() {
  const [params, setParams] = useSearchParams()
  const token = params.get('token')
  const [state, setState] = useState<'ready' | 'loading' | 'verified' | 'invalid'>('ready')
  const [error, setError] = useState('')
  const verify = async () => {
    setError('')
    setState('loading')
    try {
      const { data } = await api.post<{ verified: boolean }>('/api/v1/auth/verify-email', { token })
      setState(data.verified ? 'verified' : 'invalid')
      setParams({}, { replace: true })
    } catch (failure) {
      setError(message(failure))
      setState('ready')
    }
  }

  return <AuthFrame title={state === 'verified' ? 'Email verified' : 'Verify your email'}>
    <div className="mt-5 space-y-4">
      {state === 'verified' ? <>
        <Feedback>Your account is ready. Sign in to open your workspace.</Feedback>
        <Link to="/login" className={authButton + ' block text-center'}>Sign in</Link>
      </> : state === 'invalid' || !token ? <>
        <Feedback error>This link is invalid, expired, or has already been used.</Feedback>
        <Link to="/verification-pending" className={authLink}>Request a new link</Link>
        <p><Link to="/login" className={authLink + ' text-sm'}>Back to sign in</Link></p>
      </> : <>
        <p className="text-sm text-slate-600">Confirm this email address to finish setting up your FinStack account.</p>
        {error && <Feedback error>{error}</Feedback>}
        <button type="button" onClick={verify} disabled={state === 'loading'} className={authButton}>
          {state === 'loading' ? 'Verifying…' : 'Verify email'}
        </button>
      </>}
    </div>
  </AuthFrame>
}
