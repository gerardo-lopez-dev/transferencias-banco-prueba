import { useMutation, useQueryClient } from '@tanstack/react-query'
import { logout } from './api'
import { SESSION_KEY } from './useSession'

export function useLogout() {
  const queryClient = useQueryClient()
  return useMutation<void, Error, void>({
    mutationFn: logout,
    onSuccess: () => {
      queryClient.setQueryData(SESSION_KEY, null)
    },
  })
}
