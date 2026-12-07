import { ApiError, type AuthResponse } from './types'

export interface RefreshCoordinator {
  refresh(): Promise<AuthResponse>
}

/**
 * Garante uma única renovação de sessão em andamento por vez. Um 401 é tentado de novo uma vez
 * depois de {@code retryDelayMs}: é a corrida entre abas, em que a outra aba acabou de
 * rotacionar o cookie (docs/architecture.md §6.1).
 */
export function createRefreshCoordinator(
  doRefresh: () => Promise<AuthResponse>,
  retryDelayMs = 500,
): RefreshCoordinator {
  let inFlight: Promise<AuthResponse> | null = null

  async function run(): Promise<AuthResponse> {
    try {
      return await doRefresh()
    } catch (error) {
      if (error instanceof ApiError && error.status === 401) {
        await delay(retryDelayMs)
        return doRefresh()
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
