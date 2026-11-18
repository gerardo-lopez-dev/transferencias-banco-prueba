import { useMutation, useQueryClient } from '@tanstack/react-query'
import { login, type LoginRequest, type SessionInfo } from './api'
import { SESSION_KEY } from './useSession'

export function useLogin() {
  const queryClient = useQueryClient()
  return useMutation<SessionInfo, Error, LoginRequest>({
    mutationFn: login,
    onSuccess: (session) => {
      queryClient.setQueryData(SESSION_KEY, session)
    },
  })
}
