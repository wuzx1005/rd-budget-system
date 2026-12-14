import http from './http'

export function createAdjustment(payload) {
  return http.post('/budget-adjustments', payload)
}

export function submitAdjustment(adjustId) {
  return http.post(`/budget-adjustments/${adjustId}/submit`)
}

export function approveAdjustment(adjustId, remark) {
  return http.post(`/budget-adjustments/${adjustId}/approve`, { remark: remark || '' })
}

export function rejectAdjustment(adjustId, remark) {
  return http.post(`/budget-adjustments/${adjustId}/reject`, { remark })
}

export function listAdjustments(params) {
  return http.get('/budget-adjustments', { params })
}

export function getAdjustment(adjustId) {
  return http.get(`/budget-adjustments/${adjustId}`)
}

export function getAdjustmentBaseline(projectId) {
  return http.get(`/projects/${projectId}/adjustment-baseline`)
}
