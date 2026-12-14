<template>
  <div v-loading="loading" class="page">
    <div class="card">
      <div class="card-title">基本信息</div>
      <el-descriptions :column="4" border>
        <el-descriptions-item label="项目编号">{{ project.projectId }}</el-descriptions-item>
        <el-descriptions-item label="项目名称">{{ project.projectName }}</el-descriptions-item>
        <el-descriptions-item label="平台">{{ project.platform || '—' }}</el-descriptions-item>
        <el-descriptions-item label="项目等级">{{ project.projectLevel || '—' }}</el-descriptions-item>
        <el-descriptions-item label="客户">{{ project.customer || '—' }}</el-descriptions-item>
        <el-descriptions-item label="客户等级">{{ project.customerGrade || '—' }}</el-descriptions-item>
        <el-descriptions-item label="立项日期">{{ project.charterDate || '—' }}</el-descriptions-item>
        <el-descriptions-item label="TR4 日期">{{ project.tr4Date || '—' }}</el-descriptions-item>
        <el-descriptions-item label="T0 日期">{{ project.t0Date || '—' }}</el-descriptions-item>
        <el-descriptions-item label="TR5 日期">{{ project.tr5Date || '—' }}</el-descriptions-item>
        <el-descriptions-item label="EWP 日期">{{ project.ewpDate || '—' }}</el-descriptions-item>
        <el-descriptions-item label="当前节点">{{ project.currentNode || '—' }}</el-descriptions-item>
        <el-descriptions-item label="项目状态">
          <el-tag :type="projectStatusType(project.status)">{{ project.status }}</el-tag>
        </el-descriptions-item>
      </el-descriptions>
      <div v-if="canWrite" class="card-actions">
        <el-button type="primary" @click="router.push(`/projects/${project.projectId}/edit`)">编辑</el-button>
      </div>
    </div>

    <div class="card">
      <div class="card-title">预算版本</div>
      <el-table :data="versions.items || []" border>
        <el-table-column prop="versionLabel" label="版本" width="100" />
        <el-table-column label="状态" width="110">
          <template #default="{ row }">
            <el-tag :type="budgetStatusType(row.status)">{{ row.status }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="金额合计" width="160" align="right">
          <template #default="{ row }">¥{{ formatAmount(row.totalAmount) }}</template>
        </el-table-column>
        <el-table-column prop="lineCount" label="行数" width="90" align="right" />
        <el-table-column prop="approvedBy" label="批准人" width="120">
          <template #default="{ row }">{{ row.approvedBy || '—' }}</template>
        </el-table-column>
        <el-table-column label="批准时间" width="170">
          <template #default="{ row }">{{ formatDateTime(row.approvedAt) }}</template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无预算版本" />
        </template>
      </el-table>
    </div>

    <div class="card">
      <div class="card-title">
        科目余额
        <span v-if="balances.versionLabel" class="text-muted">（有效版本 {{ balances.versionLabel }}）</span>
      </div>
      <el-table :data="balances.items || []" border max-height="480">
        <el-table-column prop="subjectCode" label="科目编码" width="140" />
        <el-table-column prop="subjectName" label="科目名称" min-width="160" />
        <el-table-column label="预算额" width="160" align="right">
          <template #default="{ row }">¥{{ formatAmount(row.baseline) }}</template>
        </el-table-column>
        <el-table-column label="已占用" width="140" align="right">
          <template #default="{ row }">¥{{ formatAmount(row.occupied) }}</template>
        </el-table-column>
        <el-table-column label="已发生" width="140" align="right">
          <template #default="{ row }">¥{{ formatAmount(row.incurred) }}</template>
        </el-table-column>
        <el-table-column label="可用余额" width="160" align="right">
          <template #default="{ row }">
            <span :class="{ negative: Number(row.available) < 0 }">¥{{ formatAmount(row.available) }}</span>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无余额数据" />
        </template>
      </el-table>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { getProject, listProjectBalances } from '../api/projects'
import { listVersions } from '../api/budgets'
import { useUserStore } from '../stores/user'
import { formatAmount, formatDateTime, budgetStatusType, projectStatusType } from '../utils/format'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const loading = ref(false)
const project = reactive({})
const versions = reactive({ items: [], effectiveVersionLabel: null })
const balances = reactive({ items: [], versionLabel: null })
const canWrite = computed(() => ['ADMIN', 'PMO'].includes(userStore.roleCode))

onMounted(async () => {
  loading.value = true
  try {
    const projectId = route.params.projectId
    const [projectRes, versionsRes, balancesRes] = await Promise.all([
      getProject(projectId),
      listVersions(projectId),
      listProjectBalances(projectId)
    ])
    Object.assign(project, projectRes.data)
    Object.assign(versions, versionsRes.data)
    Object.assign(balances, balancesRes.data)
  } finally {
    loading.value = false
  }
})
</script>

<style scoped>
.card-actions {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}
</style>
