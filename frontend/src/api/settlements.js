import http from './http'

export function listEwpProjects() {
  return http.get('/settlements/ewp-projects')
}

export function markPendingSettlement(projectId) {
  return http.post(`/projects/${projectId}/mark-pending-settlement`)
}

export function createSettlement(projectId) {
  return http.post(`/projects/${projectId}/settlements`)
}

export function listSettlements(params) {
  return http.get('/settlements', { params })
}

export function getSettlement(settlementId) {
  return http.get(`/settlements/${settlementId}`)
}

export function reopenSettlement(settlementId, remark) {
  return http.post(`/settlements/${settlementId}/reopen`, { remark: remark || null })
}
