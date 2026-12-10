import { ApiError, type AuthResponse } from './types'

export interface RefreshCoordinator {
  refresh(): Promise<AuthResponse>
}

/** Subconjunto da Web Locks API usado aqui. */
export interface LockManagerLike {
  request<T>(name: string, callback: () => Promise<T>): Promise<T>
}

const LOCK_NAME = 'gp-session-refresh'

function browserLocks(): LockManagerLike | undefined {
  if (typeof navigator === 'undefined' || !('locks' in navigator) || !navigator.locks) {
    return undefined
  }
  return navigator.locks as unknown as LockManagerLike
}

/**
 * Garante uma única renovação de sessão em andamento por vez nesta aba e, com a Web Locks API, uma
 * por vez entre todas as abas: cada aba só envia o refresh depois que a anterior gravou o cookie
 * novo. Sem a Web Locks API, um 401 é tentado de novo uma vez depois de {@code retryDelayMs} (a
 * outra aba acabou de rotacionar o cookie; docs/architecture.md §6.1).
 */
export function createRefreshCoordinator(
  doRefresh: () => Promise<AuthResponse>,
  retryDelayMs = 500,
  locks: LockManagerLike | undefined = browserLocks(),
): RefreshCoordinator {
  let inFlight: Promise<AuthResponse> | null = null

  function exclusive(): Promise<AuthResponse> {
    return locks ? locks.request(LOCK_NAME, doRefresh) : doRefresh()
  }

  async function run(): Promise<AuthResponse> {
    try {
      return await exclusive()
    } catch (error) {
      if (error instanceof ApiError && error.status === 401) {
        await delay(retryDelayMs)
        return exclusive()
      }
      throw error
    }
  }

  return {
    refresh() {
      if (!inFlight) {
        inFlight = run().finally(() => {
          inFlight = null
        })
      }
      return inFlight
    },
  }
}

function delay(ms: number): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, ms))
}
