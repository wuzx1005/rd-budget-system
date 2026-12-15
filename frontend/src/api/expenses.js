import http from './http'

export function listExpenses(params) {
  return http.get('/expense-requests', { params })
}

export function createExpense(payload) {
  return http.post('/expense-requests', payload)
}

export function getExpense(requestId) {
  return http.get(`/expense-requests/${requestId}`)
}

export function updateExpense(requestId, payload) {
  return http.put(`/expense-requests/${requestId}`, payload)
}

export function submitExpense(requestId) {
  return http.post(`/expense-requests/${requestId}/submit`)
}

export function approveExpense(requestId, remark) {
  return http.post(`/expense-requests/${requestId}/approve`, { remark: remark || null })
}

export function rejectExpense(requestId, remark) {
  return http.post(`/expense-requests/${requestId}/reject`, { remark })
}

export function voidExpense(requestId, remark) {
  return http.post(`/expense-requests/${requestId}/void`, { remark: remark || null })
}

export function payExpense(requestId, remark) {
  return http.post(`/expense-requests/${requestId}/pay`, { remark: remark || null })
}
