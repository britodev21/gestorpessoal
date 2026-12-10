import { useMemo, useState, type FormEvent } from 'react'
import { Link, useSearchParams } from 'react-router'
import { FormAlert } from '../components/FormAlert'
import { FormField } from '../components/FormField'
import { fieldErrorsOf, toFormError, type FormError } from '../components/apiErrors'
import { useAuth } from '../contexts/useAuth'
import { useOnlineStatus } from '../hooks/useOnlineStatus'
import { AuthLayout } from '../layouts/AuthLayout'
import { createAuthApi } from '../services/authApi'
import styles from './AuthForm.module.css'
import { confirmationError, passwordError } from './passwordRules'

export function ResetPasswordPage() {
  const { api } = useAuth()
  const authApi = useMemo(() => createAuthApi(api), [api])
  const online = useOnlineStatus()
  const [params] = useSearchParams()
  const token = params.get('token')
  const [password, setPassword] = useState('')
  const [confirmation, setConfirmation] = useState('')
  const [submitting, setSubmitting] = useState(false)
  const [done, setDone] = useState(false)
  const [error, setError] = useState<FormError | null>(null)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!token) return
    const errors: Record<string, string> = {}
    const passwordProblem = passwordError(password)
    if (passwordProblem) errors.newPassword = passwordProblem
    const confirmationProblem = confirmationError(password, confirmation)
    if (!passwordProblem && confirmationProblem) errors.confirmation = confirmationProblem
    setFieldErrors(errors)
    setError(null)
    if (Object.keys(errors).length > 0) return

    setSubmitting(true)
    try {
      await authApi.resetPassword(token, password)
      setDone(true)
    } catch (err) {
      setError(toFormError(err))
      setFieldErrors(fieldErrorsOf(err))
    } finally {
      setSubmitting(false)
    }
  }

  const footer = <Link to="/entrar">Voltar para o login</Link>

  if (!token) {
    return (
      <AuthLayout title="Redefinir senha" footer={footer}>
        <FormAlert title="Link inválido" detail="Solicite um novo link de redefinição de senha." />
        <Link to="/esqueci-senha">Pedir um novo link</Link>
      </AuthLayout>
    )
  }

  if (done) {
    return (
      <AuthLayout title="Redefinir senha">
        <FormAlert tone="success" title="Senha alterada" detail="Entre com a sua nova senha." />
        <Link className={styles.primary} to="/entrar" style={{ textAlign: 'center', textDecoration: 'none' }}>Entrar</Link>
      </AuthLayout>
    )
  }

  return (
    <AuthLayout title="Redefinir senha" subtitle="Escolha uma nova senha para a sua conta." footer={footer}>
      <form className={styles.form} noValidate onSubmit={handleSubmit}>
        {error && <FormAlert {...error} />}
        {error && <Link to="/esqueci-senha">Pedir um novo link</Link>}
        <FormField label="Nova senha" type="password" autoComplete="new-password" value={password}
          onChange={(e) => setPassword(e.target.value)} error={fieldErrors.newPassword} />
        <FormField label="Confirmar senha" type="password" autoComplete="new-password" value={confirmation}
          onChange={(e) => setConfirmation(e.target.value)} error={fieldErrors.confirmation} />
        <button className={styles.primary} type="submit" aria-busy={submitting || undefined} disabled={!online || submitting}>
          {submitting ? 'Salvando…' : 'Salvar nova senha'}
        </button>
      </form>
    </AuthLayout>
  )
}
