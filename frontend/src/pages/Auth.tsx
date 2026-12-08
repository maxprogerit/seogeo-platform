import { useState, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { auth, post } from '../api'
import { useMeta } from '../components/Layout'
import { ErrorText } from '../components/ui'

function AuthShell({ title, children }: { title: string; children: React.ReactNode }) {
  return (
    <div className="auth">
      <div className="card card-pad stack">
        <div className="row"><img src="/favicon.svg" width={28} height={28} alt="" /><b style={{ fontSize: 16 }}>SeoGeo</b></div>
        <h1>{title}</h1>
        {children}
      </div>
    </div>
  )
}

export function LoginPage() {
  const navigate = useNavigate()
  const meta = useMeta()
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState<unknown>(null)
  const [busy, setBusy] = useState(false)

  const login = async (e?: FormEvent, creds = { email, password }) => {
    e?.preventDefault()
    setBusy(true)
    setError(null)
    try {
      const r = await post<{ accessToken: string }>('/api/auth/login', creds)
      auth.set(r.accessToken)
      navigate('/')
    } catch (err) {
      setError(err)
    } finally {
      setBusy(false)
    }
  }

  return (
    <AuthShell title="Log in">
      {meta.data?.demo && (
        <div className="demo-box stack" style={{ gap: 8 }}>
          <span>A demo workspace with a crawled site, audit, content and 8 weeks of AI visibility data is ready.</span>
          <button className="btn primary" disabled={busy}
            onClick={() => login(undefined, { email: 'demo@seogeo.dev', password: 'demo-password' })}>
            Open the demo workspace
          </button>
        </div>
      )}
      <form onSubmit={login}>
        <label className="field">Email<input type="email" autoComplete="email" required value={email} onChange={e => setEmail(e.target.value)} /></label>
        <label className="field">Password<input type="password" autoComplete="current-password" required value={password} onChange={e => setPassword(e.target.value)} /></label>
        <ErrorText error={error} />
        <button className="btn primary" disabled={busy}>Log in</button>
      </form>
      {meta.data?.registrationEnabled !== false && (
        <p className="muted small">No account? <Link to="/register">Create a workspace</Link></p>
      )}
    </AuthShell>
  )
}

export function RegisterPage() {
  const navigate = useNavigate()
  const meta = useMeta()
  const [form, setForm] = useState({ companyName: '', email: '', password: '' })
  const [error, setError] = useState<unknown>(null)
  const [busy, setBusy] = useState(false)
  const set = (k: keyof typeof form) => (e: React.ChangeEvent<HTMLInputElement>) => setForm({ ...form, [k]: e.target.value })

  const submit = async (e: FormEvent) => {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      const r = await post<{ accessToken: string }>('/api/auth/register', form)
      auth.set(r.accessToken)
      navigate('/')
    } catch (err) {
      setError(err)
    } finally {
      setBusy(false)
    }
  }

  return (
    <AuthShell title="Create a workspace">
      {meta.data?.registrationEnabled === false ? (
        <p className="muted">Sign-up is switched off on this public demo. <Link to="/login">Open the demo workspace</Link> instead.</p>
      ) : <form onSubmit={submit}>
        <label className="field">Company<input required value={form.companyName} onChange={set('companyName')} /></label>
        <label className="field">Email<input type="email" autoComplete="email" required value={form.email} onChange={set('email')} /></label>
        <label className="field">Password<input type="password" autoComplete="new-password" minLength={8} required value={form.password} onChange={set('password')} /></label>
        <ErrorText error={error} />
        <button className="btn primary" disabled={busy}>Create workspace</button>
      </form>}
      <p className="muted small">Already have one? <Link to="/login">Log in</Link></p>
    </AuthShell>
  )
}
