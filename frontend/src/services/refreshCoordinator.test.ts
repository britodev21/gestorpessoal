import { afterEach, describe, expect, it, vi } from 'vitest'
import { createRefreshCoordinator, type LockManagerLike } from './refreshCoordinator'
import { ApiError, type AuthResponse } from './types'

const session: AuthResponse = {
  accessToken: 'token',
  tokenType: 'Bearer',
  expiresIn: 900,
  user: { id: 'u1', name: 'Ana', email: 'ana@x.com' },
}

afterEach(() => {
  vi.useRealTimers()
})

describe('refreshCoordinator', () => {
  it('shares a single in-flight refresh between concurrent callers', async () => {
    let resolve!: (value: AuthResponse) => void
    const doRefresh = vi.fn(() => new Promise<AuthResponse>((r) => { resolve = r }))
    const coordinator = createRefreshCoordinator(doRefresh)

    const all = Promise.all([coordinator.refresh(), coordinator.refresh(), coordinator.refresh()])
    resolve(session)

    expect(await all).toEqual([session, session, session])
    expect(doRefresh).toHaveBeenCalledTimes(1)
  })

  it('starts a new refresh once the previous one has settled', async () => {
    const doRefresh = vi.fn(async () => session)
    const coordinator = createRefreshCoordinator(doRefresh)

    await coordinator.refresh()
    await coordinator.refresh()

    expect(doRefresh).toHaveBeenCalledTimes(2)
  })

  it('retries once after a 401 and succeeds', async () => {
    vi.useFakeTimers()
    const doRefresh = vi.fn<() => Promise<AuthResponse>>()
      .mockRejectedValueOnce(new ApiError(401, 'Sessão expirada'))
      .mockResolvedValueOnce(session)
    const coordinator = createRefreshCoordinator(doRefresh, 500)

    const result = coordinator.refresh()
    await vi.advanceTimersByTimeAsync(500)

    await expect(result).resolves.toBe(session)
    expect(doRefresh).toHaveBeenCalledTimes(2)
  })

  it('rejects when the retry also fails', async () => {
    vi.useFakeTimers()
    const doRefresh = vi.fn<() => Promise<AuthResponse>>()
      .mockRejectedValue(new ApiError(401, 'Sessão expirada'))
    const coordinator = createRefreshCoordinator(doRefresh, 500)

    const result = coordinator.refresh()
    const assertion = expect(result).rejects.toMatchObject({ status: 401 })
    await vi.advanceTimersByTimeAsync(500)

    await assertion
    expect(doRefresh).toHaveBeenCalledTimes(2)
  })

  it('serializes refreshes across tabs with the Web Locks API when available', async () => {
    const lockNames: string[] = []
    const locks: LockManagerLike = {
      request<T>(name: string, callback: () => Promise<T>) {
        lockNames.push(name)
        return callback()
      },
    }
    const doRefresh = vi.fn(async () => session)
    const coordinator = createRefreshCoordinator(doRefresh, 500, locks)

    await expect(coordinator.refresh()).resolves.toBe(session)

    expect(lockNames).toEqual(['gp-session-refresh'])
  })

  it('does not retry errors other than 401', async () => {
    const doRefresh = vi.fn<() => Promise<AuthResponse>>().mockRejectedValue(new TypeError('Failed to fetch'))
    const coordinator = createRefreshCoordinator(doRefresh, 500)

    await expect(coordinator.refresh()).rejects.toBeInstanceOf(TypeError)
    expect(doRefresh).toHaveBeenCalledTimes(1)
  })
})
