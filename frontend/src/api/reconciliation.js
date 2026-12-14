import http from './http'

export function getReconciliation(projectId) {
  return http.get(`/projects/${projectId}/reconciliation`)
}

export function exportReconciliation(projectId) {
  return http.get(`/projects/${projectId}/reconciliation/export`, { responseType: 'blob' })
}
