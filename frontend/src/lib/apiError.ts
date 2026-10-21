import axios from 'axios'
import type { ApiError } from '../types/api'

export function message(error: unknown): string {
  if (!axios.isAxiosError<ApiError>(error)) return 'Request failed. Please try again.'
  if (!error.response) return 'Unable to reach the API. Check your connection or try again shortly.'

  const status = error.response.status
  if (status === 502 || status === 503 || status === 504) {
    return 'FinStack is temporarily unavailable. Please try again in a moment.'
  }
  if (status >= 500) return 'FinStack encountered a server error. Please try again later.'

  const detail = error.response.data
  return detail && typeof detail === 'object' && typeof detail.message === 'string'
    ? detail.message
    : status === 403 ? 'You do not have permission to do that.' : 'Request failed. Please try again.'
}
