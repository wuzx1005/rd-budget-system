import http from './http'

export function fetchSummary() {
  return http.get('/dashboard/summary')
}
