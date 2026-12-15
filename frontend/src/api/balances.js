import http from './http'

export function getBalance(projectId, subjectCode) {
  return http.get('/balances', { params: { projectId, subjectCode } })
}

export function getBalanceDrilldown(projectId, subjectCode) {
  return http.get('/balances/drilldown', { params: { projectId, subjectCode } })
}
