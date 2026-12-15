export function formatAmount(value) {
  const number = Number(value ?? 0)
  if (Number.isNaN(number)) {
    return '0.00'
  }
  return number.toLocaleString('zh-CN', {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2
  })
}

export function formatRate(rate) {
  if (rate === null || rate === undefined || Number.isNaN(Number(rate))) {
    return '—'
  }
  return `${(Number(rate) * 100).toFixed(2)}%`
}

export function formatDateTime(value) {
  if (!value) {
    return '—'
  }
  return String(value).replace('T', ' ').slice(0, 16)
}

export const BUDGET_STATUS_TYPES = {
  草稿: 'info',
  会审中: 'primary',
  已批准: 'success',
  已冻结: 'success',
  已驳回: 'danger',
  已作废: 'danger'
}

export const PROJECT_STATUS_TYPES = {
  未立项: 'info',
  立项中: 'warning',
  立项完成: 'success',
  开发中: 'primary',
  进行中: 'primary',
  已结项: 'info',
  待结算: 'warning',
  已结算: 'success'
}

export function budgetStatusType(status) {
  return BUDGET_STATUS_TYPES[status] || 'info'
}

export function projectStatusType(status) {
  return PROJECT_STATUS_TYPES[status] || 'info'
}

export const ADJUST_STATUS_TYPES = {
  草稿: 'info',
  待审批: 'primary',
  已批准: 'success',
  已驳回: 'danger'
}

export function adjustmentStatusType(status) {
  return ADJUST_STATUS_TYPES[status] || 'info'
}

export const EXPENSE_STATUS_TYPES = {
  草稿: 'info',
  提交待审: 'primary',
  审批通过占用: 'success',
  已支付核销: 'success',
  已驳回: 'danger',
  已作废: 'danger'
}

export function expenseStatusType(status) {
  return EXPENSE_STATUS_TYPES[status] || 'info'
}

export const INSUFFICIENT_LABEL = '余额不足-待补救'
