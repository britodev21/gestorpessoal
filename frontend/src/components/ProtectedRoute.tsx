import { Navigate, Outlet, useLocation } from 'react-router'
import { useAuth } from '../contexts/useAuth'
import { ConnectionProblem } from './ConnectionProblem'
import { LoadingScreen } from './LoadingScreen'

export function ProtectedRoute() {
  const { status, retry } = useAuth()
  const location = useLocation()
  if (status === 'loading') {
    return <LoadingScreen />
  }
  if (status === 'unavailable') {
    return <ConnectionProblem onRetry={() => void retry()} />
  }
  if (status === 'anonymous') {
    // Volta para onde ia depois de entrar (o link de um convite, por exemplo, §10.14).
    const target = `${location.pathname}${location.search}`
    return <Navigate to={target === '/' ? '/entrar' : `/entrar?voltar=${encodeURIComponent(target)}`} replace />
  }
  return <Outlet />
}
