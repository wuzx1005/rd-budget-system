<template>
  <el-container class="layout">
    <el-aside width="220px" class="sidebar">
      <div class="brand">研发预算管理</div>
      <el-menu :default-active="activeMenu" router class="menu">
        <el-menu-item v-for="menu in menus" :key="menu.key" :index="menu.path">
          {{ menu.title }}
        </el-menu-item>
      </el-menu>
    </el-aside>
    <el-container class="body">
      <el-header height="56px" class="header">
        <div class="page-title">{{ pageTitle }}</div>
        <el-dropdown class="user-menu" trigger="click" @command="handleCommand">
          <span class="user-trigger">
            {{ userStore.displayName }}（{{ roleLabel }}）
            <span class="caret">▾</span>
          </span>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="logout">退出</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </el-header>
      <el-main class="main">
        <router-view />
      </el-main>
    </el-container>
  </el-container>
</template>

<script setup>
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useUserStore } from '../stores/user'
import { menusForRole, ROLE_LABELS } from '../constants/roles'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const menus = computed(() => menusForRole(userStore.roleCode))
const roleLabel = computed(() => ROLE_LABELS[userStore.roleCode] || userStore.roleCode)
const pageTitle = computed(() => route.meta?.title || '')
const activeMenu = computed(() => {
  if (route.path.startsWith('/projects')) {
    return '/projects'
  }
  if (route.path.startsWith('/budgets/review')) {
    return '/budgets/review'
  }
  if (route.path.startsWith('/budgets/adjustment-approval')) {
    return '/budgets/adjustment-approval'
  }
  if (route.path.startsWith('/budgets/adjustments')) {
    return '/budgets/adjustments'
  }
  if (route.path.startsWith('/budgets/audit')) {
    return '/budgets/audit'
  }
  if (route.path.startsWith('/budgets/reconciliation')) {
    return '/budgets/reconciliation'
  }
  if (route.path.startsWith('/budgets/entry')) {
    return '/budgets/entry'
  }
  if (route.path.startsWith('/subjects')) {
    return '/subjects'
  }
  if (route.path.startsWith('/expenses/approval') || (route.path.startsWith('/expenses/') && route.path.endsWith('/approval'))) {
    return '/expenses/approval'
  }
  if (route.path.startsWith('/expenses')) {
    return '/expenses'
  }
  if (route.path.startsWith('/reports')) {
    return '/reports/execution'
  }
  if (route.path.startsWith('/settlements')) {
    return '/settlements'
  }
  return '/dashboard'
})

function handleCommand(command) {
  if (command === 'logout') {
    userStore.clear()
    router.replace('/login')
  }
}
</script>

<style scoped>
.layout {
  min-height: 100vh;
}

.sidebar {
  background: #fff;
  border-right: 1px solid #ebeef5;
  display: flex;
  flex-direction: column;
}

.brand {
  height: 56px;
  line-height: 56px;
  padding: 0 20px;
  font-size: 16px;
  font-weight: 600;
  color: #409eff;
  border-bottom: 1px solid #ebeef5;
}

.menu {
  border-right: none;
}

.menu :deep(.el-menu-item.is-active) {
  border-left: 3px solid #409eff;
  background: #ecf5ff;
  color: #409eff;
}

.body {
  min-width: 0;
}

.header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  background: #fff;
  border-bottom: 1px solid #ebeef5;
  padding: 0 24px;
}

.page-title {
  font-size: 18px;
  font-weight: 600;
}

.user-trigger {
  cursor: pointer;
  font-size: 14px;
  color: #303133;
}

.caret {
  color: #909399;
  margin-left: 4px;
}

.main {
  padding: 24px;
}
</style>
