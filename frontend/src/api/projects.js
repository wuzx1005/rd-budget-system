import http from './http'

export function listProjects(params) {
  return http.get('/projects', { params })
}

export function getProject(projectId) {
  return http.get(`/projects/${projectId}`)
}

export function createProject(payload) {
  return http.post('/projects', payload)
}

export function updateProject(projectId, payload) {
  return http.put(`/projects/${projectId}`, payload)
}

export function deleteProject(projectId) {
  return http.delete(`/projects/${projectId}`)
}

export function listProjectBalances(projectId) {
  return http.get(`/projects/${projectId}/balances`)
}

export function getPhaseMonths(projectId) {
  return http.get(`/projects/${projectId}/phase-months`)
}
