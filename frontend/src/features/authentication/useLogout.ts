import { useMutation, useQueryClient } from '@tanstack/react-query'
import { logout } from './api'
import { clearSession } from './useSession'

export function useLogout() {
  const queryClient = useQueryClient()
  return useMutation<void, Error, void>({
    mutationFn: logout,
    onSuccess: () => {
      clearSession(queryClient)
    },
  })
}
