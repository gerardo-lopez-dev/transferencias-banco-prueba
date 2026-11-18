import type { Role } from './api'

/** Home screen of each role. Exhaustive: adding a role to the contract breaks the build here. */
export function homePathFor(role: Role): string {
  switch (role) {
    case 'CLIENTE':
      return '/cuentas'
    case 'OPERADOR':
      return '/operaciones'
    default: {
      const unreachable: never = role
      return unreachable
    }
  }
}
