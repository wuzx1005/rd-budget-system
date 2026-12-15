import http from './http'

export function getBudgetExecutionReport(params) {
  return http.get('/reports/budget-execution', { params })
}

export function exportBudgetExecutionReport(params) {
  return http.get('/reports/budget-execution/export', { params, responseType: 'blob' })
}

export function resolveExportFilename(headers, fallback = 'budget-execution-report.xlsx') {
  const disposition = headers?.['content-disposition'] || headers?.['Content-Disposition'] || ''
  const match = /filename\*?=(?:UTF-8''|")?([^";]+)/i.exec(disposition)
  if (!match || !match[1]) {
    return fallback
  }
  const raw = match[1].replace(/"/g, '').trim()
  try {
    return decodeURIComponent(raw)
  } catch (error) {
    return raw
  }
}
