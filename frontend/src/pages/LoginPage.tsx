import { useState, type FormEvent } from 'react'
import { Link, Navigate, useNavigate, useSearchParams } from 'react-router'
import { FormAlert } from '../components/FormAlert'
import { FormField } from '../components/FormField'
import { fieldErrorsOf, toFormError, type FormError } from '../components/apiErrors'
import { useAuth } from '../contexts/useAuth'
import { useOnlineStatus } from '../hooks/useOnlineStatus'
import { AuthLayout } from '../layouts/AuthLayout'
import { returnQuery, returnTarget } from '../services/returnTo'
import styles from './AuthForm.module.css'

export function LoginPage() {
  const { status, login } = useAuth()
  const online = useOnlineStatus()
  const navigate = useNavigate()
  const [search] = useSearchParams()
  const target = returnTarget(search)
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState<FormError | null>(null)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})

  if (status === 'authenticated') {
    return <Navigate to={target} replace />
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const errors: Record<string, string> = {}
    if (!email.trim()) errors.email = 'Informe o e-mail.'
    if (!password) errors.password = 'Informe a senha.'
    setFieldErrors(errors)
    setError(null)
    if (Object.keys(errors).length > 0) return

    setSubmitting(true)
    try {
      await login(email, password)
      navigate(target, { replace: true })
    } catch (err) {
      setError(toFormError(err))
      setFieldErrors(fieldErrorsOf(err))
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <AuthLayout
      title="Entrar"
      subtitle="Que bom ver você de novo."
      footer={<>Ainda não tem conta? <Link to={`/cadastro${returnQuery(target)}`}>Criar conta</Link></>}
    >
      <form className={styles.form} noValidate onSubmit={handleSubmit}>
        {error && <FormAlert {...error} />}
        <FormField label="E-mail" type="email" autoComplete="email" value={email}
          onChange={(e) => setEmail(e.target.value)} error={fieldErrors.email} />
        <FormField label="Senha" type="password" autoComplete="current-password" value={password}
          onChange={(e) => setPassword(e.target.value)} error={fieldErrors.password} />
        <Link className={styles.secondaryLink} to="/esqueci-senha">Esqueci minha senha</Link>
        <button className={styles.primary} type="submit" aria-busy={submitting || undefined} disabled={!online || submitting}>
          {submitting ? 'Entrando…' : 'Entrar'}
        </button>
      </form>
    </AuthLayout>
  )
}
