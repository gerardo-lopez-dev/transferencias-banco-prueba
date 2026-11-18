import { clsx, type ClassValue } from 'clsx'
import { twMerge } from 'tailwind-merge'

/** Merges class names and resolves Tailwind conflicts (used by every shadcn component). */
export function cn(...inputs: ClassValue[]) {
  return twMerge(clsx(inputs))
}
