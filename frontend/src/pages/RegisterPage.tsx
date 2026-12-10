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
import { confirmationError, passwordError } from './passwordRules'

export function RegisterPage() {
  const { status, register } = useAuth()
  const online = useOnlineStatus()
  const navigate = useNavigate()
  const [search] = useSearchParams()
  const target = returnTarget(search)
  const [name, setName] = useState('')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [confirmation, setConfirmation] = useState('')
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState<FormError | null>(null)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})

  if (status === 'authenticated') {
    return <Navigate to={target} replace />
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const errors: Record<string, string> = {}
    if (!name.trim()) errors.name = 'Informe seu nome.'
    if (!email.trim()) errors.email = 'Informe o e-mail.'
    const passwordProblem = passwordError(password)
    if (passwordProblem) errors.password = passwordProblem
    const confirmationProblem = confirmationError(password, confirmation)
    if (!passwordProblem && confirmationProblem) errors.confirmation = confirmationProblem
    setFieldErrors(errors)
    setError(null)
    if (Object.keys(errors).length > 0) return

    setSubmitting(true)
    try {
      await register(name, email, password)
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
      title="Criar conta"
      subtitle="Seu espaço financeiro fica pronto em segundos."
      footer={<>Já tem conta? <Link to={`/entrar${returnQuery(target)}`}>Entrar</Link></>}
    >
      <form className={styles.form} noValidate onSubmit={handleSubmit}>
        {error && <FormAlert {...error} />}
        <FormField label="Nome" autoComplete="name" value={name}
          onChange={(e) => setName(e.target.value)} error={fieldErrors.name} />
        <FormField label="E-mail" type="email" autoComplete="email" value={email}
          onChange={(e) => setEmail(e.target.value)} error={fieldErrors.email} />
        <FormField label="Senha" type="password" autoComplete="new-password" value={password}
          onChange={(e) => setPassword(e.target.value)} error={fieldErrors.password} />
        <FormField label="Confirmar senha" type="password" autoComplete="new-password" value={confirmation}
          onChange={(e) => setConfirmation(e.target.value)} error={fieldErrors.confirmation} />
        <button className={styles.primary} type="submit" aria-busy={submitting || undefined} disabled={!online || submitting}>
          {submitting ? 'Criando conta…' : 'Criar conta'}
        </button>
      </form>
    </AuthLayout>
  )
}
