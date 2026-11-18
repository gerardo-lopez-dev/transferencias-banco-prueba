import { useMutation } from '@tanstack/react-query'
import { requestWithHeaders, type ClaimClassification, type ClaimRequest } from '../../api/client'

export type { ClaimClassification }
export type ClassifierSource = 'LLM' | 'SIMULATED' | 'RULES'

export interface ClassifiedClaim {
  readonly classification: ClaimClassification
  readonly source: ClassifierSource
}

function toSource(value: string | null): ClassifierSource {
  return value === 'LLM' || value === 'SIMULATED' ? value : 'RULES'
}

/** POST /api/v1/claims/classify. The source comes from the `X-Classifier-Source` header (default RULES). */
export async function classifyClaim(text: string, signal?: AbortSignal): Promise<ClassifiedClaim> {
  const body: ClaimRequest = { text }
  const { data, headers } = await requestWithHeaders<ClaimClassification>('/api/v1/claims/classify', {
    method: 'POST',
    body,
    ...(signal ? { signal } : {}),
  })
  return { classification: data, source: toSource(headers.get('X-Classifier-Source')) }
}

/** Classification is not a money mutation, but it costs an LLM call: never retried automatically. */
export function useClassifyClaim() {
  return useMutation({ mutationFn: (text: string) => classifyClaim(text), retry: false })
}
