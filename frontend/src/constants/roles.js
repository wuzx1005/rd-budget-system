export const ROLE_LABELS = {
  ADMIN: '管理员',
  FINANCE: '财务专员',
  FIN_LEAD: '财务负责人',
  APPLICANT: '申请人',
  PM: '项目经理',
  PMO: 'PMO',
  AUDITOR: '审计员'
}

export const ALL_ROLES = Object.keys(ROLE_LABELS)

export const MENUS = [
  { key: 'dashboard', title: '首页', path: '/dashboard', roles: ALL_ROLES },
  { key: 'projects', title: '项目管理', path: '/projects', roles: ALL_ROLES },
  { key: 'subjects', title: '科目字典', path: '/subjects', roles: ['ADMIN', 'FINANCE', 'FIN_LEAD'] },
  { key: 'budget-entry', title: '预算录入', path: '/budgets/entry', roles: ['ADMIN', 'FINANCE', 'PM'] },
  { key: 'budget-review', title: '预算会审', path: '/budgets/review', roles: ['ADMIN', 'FIN_LEAD', 'AUDITOR'] },
  { key: 'adjustment', title: '调整申请', path: '/budgets/adjustments', roles: ['ADMIN', 'FINANCE'] },
  { key: 'adjustment-approval', title: '调整审批', path: '/budgets/adjustment-approval', roles: ['ADMIN', 'FIN_LEAD', 'AUDITOR'] },
  { key: 'audit', title: '审计检索', path: '/budgets/audit', roles: ['ADMIN', 'FIN_LEAD', 'AUDITOR'] },
  { key: 'reconciliation', title: '对账视图', path: '/budgets/reconciliation', roles: ['ADMIN', 'FINANCE', 'FIN_LEAD', 'AUDITOR'] },
  { key: 'expenses', title: '费用申请', path: '/expenses', roles: ['ADMIN', 'APPLICANT'] },
  { key: 'expense-approval', title: '费用审批', path: '/expenses/approval', roles: ['ADMIN', 'FIN_LEAD', 'AUDITOR'] },
  { key: 'report-execution', title: '执行报表', path: '/reports/execution', roles: ALL_ROLES },
  { key: 'ewp-settlement', title: 'EWP 结算', path: '/settlements', roles: ['ADMIN', 'PMO'] }
]

export function menusForRole(role) {
  return MENUS.filter((menu) => menu.roles.includes(role))
}

export function hasRole(role, roles) {
  return roles.includes(role)
}
