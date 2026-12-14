import http from './http'

export function listVersions(projectId) {
  return http.get(`/projects/${projectId}/budget-versions`)
}

export function createVersion(projectId) {
  return http.post(`/projects/${projectId}/budget-versions`)
}

export function getVersion(id) {
  return http.get(`/budget-versions/${id}`)
}

export function listReviewVersions(params) {
  return http.get('/budget-versions', { params })
}

export function saveLines(id, payload) {
  return http.put(`/budget-versions/${id}/lines`, payload)
}

export function submitVersion(id) {
  return http.post(`/budget-versions/${id}/submit`)
}

export function approveVersion(id, remark) {
  return http.post(`/budget-versions/${id}/approve`, { remark: remark || '' })
}

export function returnVersion(id, remark) {
  return http.post(`/budget-versions/${id}/return`, { remark })
}
