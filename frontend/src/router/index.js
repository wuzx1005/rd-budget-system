import { createRouter, createWebHistory } from 'vue-router'
import { useUserStore } from '../stores/user'
import MainLayout from '../layouts/MainLayout.vue'

const routes = [
  {
    path: '/login',
    name: 'login',
    component: () => import('../views/LoginView.vue'),
    meta: { title: '登录', public: true }
  },
  {
    path: '/',
    component: MainLayout,
    redirect: '/dashboard',
    children: [
      {
        path: 'dashboard',
        name: 'dashboard',
        component: () => import('../views/DashboardView.vue'),
        meta: { title: '首页' }
      },
      {
        path: 'projects',
        name: 'projects',
        component: () => import('../views/ProjectListView.vue'),
        meta: { title: '项目管理' }
      },
      {
        path: 'projects/new',
        name: 'project-create',
        component: () => import('../views/ProjectFormView.vue'),
        meta: { title: '新建项目', roles: ['ADMIN', 'PMO'] }
      },
      {
        path: 'projects/:projectId',
        name: 'project-detail',
        component: () => import('../views/ProjectDetailView.vue'),
        meta: { title: '项目详情' }
      },
      {
        path: 'projects/:projectId/edit',
        name: 'project-edit',
        component: () => import('../views/ProjectFormView.vue'),
        meta: { title: '编辑项目', roles: ['ADMIN', 'PMO'] }
      },
      {
        path: 'subjects',
        name: 'subjects',
        component: () => import('../views/SubjectListView.vue'),
        meta: { title: '科目字典', roles: ['ADMIN', 'FINANCE', 'FIN_LEAD'] }
      },
      {
        path: 'budgets/entry',
        name: 'budget-entry',
        component: () => import('../views/BudgetEntryView.vue'),
        meta: { title: '预算录入', roles: ['ADMIN', 'FINANCE', 'PM'] }
      },
      {
        path: 'budgets/review',
        name: 'budget-review',
        component: () => import('../views/BudgetReviewView.vue'),
        meta: { title: '预算会审', roles: ['ADMIN', 'FIN_LEAD', 'AUDITOR'] }
      },
      {
        path: 'budgets/adjustments',
        name: 'budget-adjustments',
        component: () => import('../views/BudgetAdjustmentView.vue'),
        meta: { title: '调整申请', roles: ['ADMIN', 'FINANCE', 'APPLICANT', 'FIN_LEAD'] }
      },
      {
        path: 'budgets/adjustment-approval',
        name: 'budget-adjustment-approval',
        component: () => import('../views/BudgetAdjustmentApprovalView.vue'),
        meta: { title: '调整审批', roles: ['ADMIN', 'FIN_LEAD', 'AUDITOR'] }
      },
      {
        path: 'budgets/audit',
        name: 'budget-audit',
        component: () => import('../views/AuditSearchView.vue'),
        meta: { title: '审计检索', roles: ['ADMIN', 'FIN_LEAD', 'AUDITOR'] }
      },
      {
        path: 'budgets/reconciliation',
        name: 'budget-reconciliation',
        component: () => import('../views/ReconciliationView.vue'),
        meta: { title: '对账视图', roles: ['ADMIN', 'FINANCE', 'FIN_LEAD', 'AUDITOR'] }
      },
      {
        path: 'expenses',
        name: 'expenses',
        component: () => import('../views/ExpenseRequestView.vue'),
        meta: { title: '费用申请', roles: ['ADMIN', 'APPLICANT'] }
      },
      {
        path: 'expenses/new',
        name: 'expense-create',
        component: () => import('../views/ExpenseFormView.vue'),
        meta: { title: '新建费用申请', roles: ['ADMIN', 'APPLICANT'] }
      },
      {
        path: 'expenses/approval',
        name: 'expense-approval',
        component: () => import('../views/ExpenseApprovalView.vue'),
        meta: { title: '费用审批', roles: ['ADMIN', 'FIN_LEAD', 'AUDITOR'] }
      },
      {
        path: 'expenses/:requestId/approval',
        name: 'expense-approval-detail',
        component: () => import('../views/ExpenseApprovalDetailView.vue'),
        meta: { title: '费用审批详情', roles: ['ADMIN', 'FIN_LEAD', 'AUDITOR'] }
      },
      {
        path: 'expenses/:requestId/edit',
        name: 'expense-edit',
        component: () => import('../views/ExpenseFormView.vue'),
        meta: { title: '编辑费用申请', roles: ['ADMIN', 'APPLICANT'] }
      },
      {
        path: 'expenses/:requestId',
        name: 'expense-detail',
        component: () => import('../views/ExpenseDetailView.vue'),
        meta: { title: '费用申请详情', roles: ['ADMIN', 'APPLICANT', 'FIN_LEAD', 'AUDITOR'] }
      },
      {
        path: 'reports/execution',
        name: 'budget-execution-report',
        component: () => import('../views/BudgetExecutionReportView.vue'),
        meta: { title: '执行报表' }
      },
      {
        path: 'settlements',
        name: 'settlements',
        component: () => import('../views/SettlementView.vue'),
        meta: { title: 'EWP 结算', roles: ['ADMIN', 'PMO'] }
      },
      {
        path: '403',
        name: 'forbidden',
        component: () => import('../views/ForbiddenView.vue'),
        meta: { title: '无权限' }
      }
    ]
  },
  {
    path: '/:pathMatch(.*)*',
    redirect: '/dashboard'
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

router.beforeEach((to) => {
  const store = useUserStore()
  if (to.path === '/login') {
    return store.isLoggedIn ? '/dashboard' : true
  }
  if (!store.isLoggedIn) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }
  const roles = to.meta?.roles
  if (roles && !roles.includes(store.roleCode)) {
    return '/403'
  }
  return true
})

router.afterEach((to) => {
  document.title = to.meta?.title ? `${to.meta.title} · 研发项目预算管理系统` : '研发项目预算管理系统'
})

export default router
