import { useMemo, useState, type FormEvent } from 'react'
import { Link } from 'react-router'
import { FormAlert } from '../components/FormAlert'
import { FormField } from '../components/FormField'
import { fieldErrorsOf, toFormError, type FormError } from '../components/apiErrors'
import { useAuth } from '../contexts/useAuth'
import { useOnlineStatus } from '../hooks/useOnlineStatus'
import { AuthLayout } from '../layouts/AuthLayout'
import { createAuthApi } from '../services/authApi'
import styles from './AuthForm.module.css'

export function ForgotPasswordPage() {
  const { api } = useAuth()
  const authApi = useMemo(() => createAuthApi(api), [api])
  const online = useOnlineStatus()
  const [email, setEmail] = useState('')
  const [submitting, setSubmitting] = useState(false)
  const [sent, setSent] = useState(false)
  const [error, setError] = useState<FormError | null>(null)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setError(null)
    if (!email.trim()) {
      setFieldErrors({ email: 'Informe o e-mail.' })
      return
    }
    setFieldErrors({})
    setSubmitting(true)
    try {
      await authApi.forgotPassword(email)
      setSent(true)
    } catch (err) {
      setError(toFormError(err))
      setFieldErrors(fieldErrorsOf(err))
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <AuthLayout
      title="Recuperar senha"
      subtitle="Enviaremos um link para você criar uma nova senha."
      footer={<Link to="/entrar">Voltar para o login</Link>}
    >
      {sent ? (
        <FormAlert tone="success" title="Verifique seu e-mail"
          detail="Se o e-mail estiver cadastrado, você vai receber um link em instantes." />
      ) : (
        <form className={styles.form} noValidate onSubmit={handleSubmit}>
          {error && <FormAlert {...error} />}
          <FormField label="E-mail" type="email" autoComplete="email" value={email}
            onChange={(e) => setEmail(e.target.value)} error={fieldErrors.email} />
          <button className={styles.primary} type="submit" aria-busy={submitting || undefined} disabled={!online || submitting}>
            {submitting ? 'Enviando…' : 'Enviar link'}
          </button>
        </form>
      )}
    </AuthLayout>
  )
}
