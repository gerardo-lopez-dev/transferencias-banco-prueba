import { z } from 'zod'
import { api } from '../../api/client'
import type { components } from '../../api/bff-schema'

export type SessionInfo = components['schemas']['SessionInfo']
export type LoginRequest = components['schemas']['LoginRequest']
export type Role = SessionInfo['role']

// External data is validated at the boundary (CONSTITUTION VI-quater T1).
const sessionInfoSchema = z.object({
  username: z.string(),
  role: z.enum(['CLIENTE', 'OPERADOR']),
  expiresAt: z.string(),
}) satisfies z.ZodType<SessionInfo>

function parseSession(data: unknown): SessionInfo {
  return sessionInfoSchema.parse(data)
}

export async function login(credentials: LoginRequest): Promise<SessionInfo> {
  return parseSession(await api.post<unknown>('/bff/session', credentials))
}

export async function getSession(signal?: AbortSignal): Promise<SessionInfo> {
  return parseSession(await api.get<unknown>('/bff/session', signal ? { signal } : undefined))
}

export async function logout(): Promise<void> {
  await api.delete<void>('/bff/session')
}
