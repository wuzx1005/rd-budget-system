<template>
  <div class="page">
    <div class="card">
      <div class="toolbar">
        <span class="toolbar-label">项目</span>
        <el-select v-model="projectId" placeholder="请选择项目" style="width: 300px" @change="load">
          <el-option
            v-for="item in projects"
            :key="item.projectId"
            :label="`${item.projectId} ${item.projectName}`"
            :value="item.projectId"
          />
        </el-select>
        <span v-if="data" class="text-muted">
          有效版本 {{ data.versionLabel }} · 调剂上限比例 {{ percent(data.capRatio) }}
        </span>
        <el-button class="toolbar-right" :disabled="!data" :loading="exporting" @click="exportCsv">
          导出 CSV
        </el-button>
      </div>

      <el-table v-loading="loading" :data="items" border show-summary :summary-method="summaryMethod">
        <el-table-column label="科目" width="190" fixed="left">
          <template #default="{ row }">{{ row.subjectCode }} {{ row.subjectName }}</template>
        </el-table-column>
        <el-table-column label="预算基线（公司承担）" min-width="180" align="right">
          <template #default="{ row }">
            <div>¥{{ formatAmount(row.baselineCompany) }}</div>
            <div class="text-muted">客户承担 ¥{{ formatAmount(row.customerBaseline) }}</div>
          </template>
        </el-table-column>
        <el-table-column label="调整累计" width="150" align="right">
          <template #default="{ row }">
            <el-button link type="primary" :class="{ negative: Number(row.adjustmentTotal) < 0 }" @click="goAudit(row)">
              {{ signed(row.adjustmentTotal) }}
            </el-button>
          </template>
        </el-table-column>
        <el-table-column label="占用" width="120" align="right">
          <template #default="{ row }">¥{{ formatAmount(row.occupied) }}</template>
        </el-table-column>
        <el-table-column label="已发生" width="120" align="right">
          <template #default="{ row }">¥{{ formatAmount(row.incurred) }}</template>
        </el-table-column>
        <el-table-column label="余额" width="140" align="right">
          <template #default="{ row }">
            <span class="amount" :class="{ negative: Number(row.balance) < 0 }">¥{{ formatAmount(row.balance) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="varianceNote" label="差异说明" min-width="260" show-overflow-tooltip />
        <template #empty>
          <el-empty description="请选择项目查看对账视图" />
        </template>
      </el-table>
    </div>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { listProjects } from '../api/projects'
import { exportReconciliation, getReconciliation } from '../api/reconciliation'
import { formatAmount } from '../utils/format'

const router = useRouter()
const projects = ref([])
const projectId = ref('')
const data = ref(null)
const items = ref([])
const loading = ref(false)
const exporting = ref(false)

function percent(ratio) {
  return `${Math.round(Number(ratio || 0) * 100)}%`
}

function signed(value) {
  const number = Number(value || 0)
  const prefix = number > 0 ? '+' : ''
  return `${prefix}¥${formatAmount(number)}`
}

async function loadProjects() {
  const { data: result } = await listProjects({ page: 1, size: 100 })
  projects.value = result.items
  projectId.value = result.items.some((item) => item.projectId === 'R27001')
    ? 'R27001'
    : result.items[0]?.projectId || ''
}

async function load() {
  data.value = null
  items.value = []
  if (!projectId.value) {
    return
  }
  loading.value = true
  try {
    const { data: result } = await getReconciliation(projectId.value)
    data.value = result
    items.value = result.items
  } catch (error) {
    data.value = null
  } finally {
    loading.value = false
  }
}

function summaryMethod({ columns }) {
  const totals = data.value?.totals
  if (!totals) {
    return []
  }
  const values = {
    科目: '合计',
    '预算基线（公司承担）': `¥${formatAmount(totals.baselineCompany)}`,
    调整累计: signed(totals.adjustmentTotal),
    占用: `¥${formatAmount(totals.occupied)}`,
    已发生: `¥${formatAmount(totals.incurred)}`,
    余额: `¥${formatAmount(totals.balance)}`,
    差异说明: ''
  }
  return columns.map((column) => values[column.label] ?? '')
}

function goAudit(row) {
  router.push({
    path: '/budgets/audit',
    query: { projectId: projectId.value, subjectCode: row.subjectCode }
  })
}

async function exportCsv() {
  exporting.value = true
  try {
    const response = await exportReconciliation(projectId.value)
    const blob = new Blob([response.data], { type: 'text/csv;charset=utf-8' })
    const url = window.URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = `reconciliation-${projectId.value}.csv`
    document.body.appendChild(link)
    link.click()
    document.body.removeChild(link)
    window.URL.revokeObjectURL(url)
    ElMessage({ message: '已导出对账 CSV', type: 'success', duration: 2000 })
  } finally {
    exporting.value = false
  }
}

onMounted(async () => {
  await loadProjects()
  await load()
})
</script>
