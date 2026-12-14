import http from './http'

export function listSubjects(params) {
  return http.get('/subjects', { params })
}

export function setSubjectEnabled(subjectCode, enabled) {
  return http.patch(`/subjects/${subjectCode}/enabled`, { enabled })
}
