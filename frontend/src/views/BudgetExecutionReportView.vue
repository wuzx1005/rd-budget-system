<template>
  <div class="page">
    <div class="card">
      <div class="filter-row">
        <div class="filter-item">
          <span class="filter-label">项目</span>
          <el-select v-model="filters.projectId" clearable placeholder="全部项目" style="width: 220px">
            <el-option
              v-for="project in projects"
              :key="project.projectId"
              :label="`${project.projectId} ${project.projectName}`"
              :value="project.projectId"
            />
          </el-select>
        </div>
        <div class="filter-item">
          <span class="filter-label">科目</span>
          <el-select v-model="filters.subjectCode" clearable filterable placeholder="全部科目" style="width: 200px">
            <el-option
              v-for="subject in subjects"
              :key="subject.subjectCode"
              :label="`${subject.subjectCode} ${subject.subjectName}`"
              :value="subject.subjectCode"
            />
          </el-select>
        </div>
        <div class="filter-item">
          <span class="filter-label">阶段</span>
          <el-select v-model="filters.phase" clearable placeholder="全部阶段" style="width: 150px">
            <el-option v-for="phase in phaseOptions" :key="phase" :label="phase" :value="phase" />
          </el-select>
        </div>
        <div class="filter-item">
          <span class="filter-label">月份</span>
          <el-date-picker
            v-model="filters.month"
            type="month"
            value-format="YYYY-MM"
            placeholder="全部月份"
            clearable
            style="width: 150px"
          />
        </div>
        <div class="filter-actions">
          <el-button type="primary" :loading="loading" @click="query">查询</el-button>
          <el-button :disabled="loading" @click="reset">重置</el-button>
          <el-button :disabled="loading" :loading="exporting" @click="exportExcel">导出 Excel</el-button>
        </div>
      </div>
      <div class="filter-hint">
        <span class="text-muted">阶段 / 月份仅作用于预算基线</span>
        <span v-if="thresholdText" class="threshold-hint">执行率 &gt; {{ thresholdText }} 高亮</span>
      </div>

      <div v-if="errorMessage" class="error-block">
        <span>{{ errorMessage }}</span>
        <el-button type="primary" link @click="load">重试</el-button>
      </div>

      <div class="summary-cards">
        <div v-for="card in summaryCards" :key="card.label" class="summary-card">
          <div class="summary-label">{{ card.label }}</div>
          <div class="summary-value" :class="card.className">{{ card.value }}</div>
        </div>
      </div>

      <el-table
        v-loading="loading"
        :data="items"
        border
        :row-class-name="rowClassName"
        class="report-table"
      >
        <el-table-column prop="projectId" label="项目编号" width="110" fixed="left" />
        <el-table-column prop="projectName" label="项目名称" min-width="170" show-overflow-tooltip />
        <el-table-column prop="subjectCode" label="科目编码" width="110" />
        <el-table-column prop="subjectName" label="科目名称" min-width="130" show-overflow-tooltip />
        <el-table-column label="预算额" width="130" align="right">
          <template #default="{ row }">
            <span class="amount">¥{{ formatAmount(row.budgetAmount) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="调整累计" width="130" align="right">
          <template #default="{ row }">
            <span class="amount" :class="{ negative: Number(row.adjustmentTotal) < 0 }">
              {{ signedAmount(row.adjustmentTotal) }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="调整后预算" width="140" align="right">
          <template #default="{ row }">
            <span class="amount">¥{{ formatAmount(row.adjustedBudget) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="占用" width="130" align="right">
          <template #default="{ row }">
            <span class="amount">¥{{ formatAmount(row.occupied) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="已发生" width="130" align="right">
          <template #default="{ row }">
            <span class="amount">¥{{ formatAmount(row.incurred) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="可用余额" width="140" align="right">
          <template #default="{ row }">
            <span class="amount" :class="{ negative: Number(row.available) < 0 }">
              ¥{{ formatAmount(row.available) }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="执行率" width="110" align="right">
          <template #default="{ row }">
            <span class="amount" :class="{ 'rate-highlight': row.highlight }">
              {{ formatRate(row.executionRate) }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="超支标记" width="100" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.highlight" type="warning" effect="dark" size="small">超支</el-tag>
            <span v-else class="text-muted">否</span>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无报表数据" />
        </template>
      </el-table>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { listProjects } from '../api/projects'
import { listSubjects } from '../api/subjects'
import {
  exportBudgetExecutionReport,
  getBudgetExecutionReport,
  resolveExportFilename
} from '../api/reports'
import { formatAmount, formatRate } from '../utils/format'

const phaseOptions = ['KO-TR4', 'TR4-T0', 'T0-TR5', 'TR5-维护']

const projects = ref([])
const subjects = ref([])
const filters = reactive({
  projectId: '',
  subjectCode: '',
  phase: '',
  month: ''
})
const appliedFilters = ref({})
const report = ref(null)
const items = ref([])
const loading = ref(false)
const exporting = ref(false)
const errorMessage = ref('')

const thresholdText = computed(() => {
  const threshold = report.value?.threshold
  if (threshold === null || threshold === undefined) {
    return ''
  }
  return Number(threshold).toFixed(2)
})

const summaryCards = computed(() => {
  const summary = report.value?.summary
  if (!summary) {
    return []
  }
  return [
    { label: '预算额合计', value: `¥${formatAmount(summary.budgetTotal)}` },
    { label: '调整后预算合计', value: `¥${formatAmount(summary.adjustedBudgetTotal)}` },
    { label: '占用合计', value: `¥${formatAmount(summary.occupiedTotal)}` },
    { label: '已发生合计', value: `¥${formatAmount(summary.incurredTotal)}` },
    {
      label: '可用余额合计',
      value: `¥${formatAmount(summary.availableTotal)}`,
      className: Number(summary.availableTotal) < 0 ? 'negative' : ''
    },
    {
      label: '超支科目数',
      value: String(summary.overBudgetSubjectCount ?? 0),
      className: 'over-budget-count'
    }
  ]
})

function signedAmount(value) {
  const number = Number(value ?? 0)
  const prefix = number > 0 ? '+' : number < 0 ? '-' : ''
  return `${prefix}¥${formatAmount(Math.abs(number))}`
}

function buildParams(source) {
  const params = {}
  Object.entries(source).forEach(([key, value]) => {
    if (value !== null && value !== undefined && String(value).trim() !== '') {
      params[key] = String(value).trim()
    }
  })
  return params
}

function rowClassName({ row }) {
  return row.highlight ? 'row-over-budget' : ''
}

async function loadOptions() {
  const [projectResponse, subjectResponse] = await Promise.all([
    listProjects({ page: 1, size: 100 }),
    listSubjects()
  ])
  projects.value = projectResponse.data.items || []
  subjects.value = subjectResponse.data || []
}

async function load() {
  loading.value = true
  errorMessage.value = ''
  try {
    const params = buildParams(filters)
    const { data } = await getBudgetExecutionReport(params)
    report.value = data
    items.value = data.items || []
    appliedFilters.value = params
  } catch (error) {
    report.value = null
    items.value = []
    errorMessage.value = '报表数据加载失败，请稍后重试'
  } finally {
    loading.value = false
  }
}

function query() {
  load()
}

function reset() {
  filters.projectId = ''
  filters.subjectCode = ''
  filters.phase = ''
  filters.month = ''
  load()
}

async function exportExcel() {
  exporting.value = true
  try {
    const response = await exportBudgetExecutionReport({ ...appliedFilters.value })
    const filename = resolveExportFilename(response.headers)
    const blob = new Blob([response.data], {
      type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'
    })
    const url = window.URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = filename
    document.body.appendChild(link)
    link.click()
    document.body.removeChild(link)
    window.URL.revokeObjectURL(url)
    ElMessage({ message: '导出成功', type: 'success', duration: 2000 })
  } finally {
    exporting.value = false
  }
}

onMounted(async () => {
  await loadOptions()
  await load()
})
</script>

<style scoped>
.filter-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 16px 20px;
}

.filter-item {
  display: flex;
  align-items: center;
  gap: 8px;
}

.filter-label {
  font-size: 14px;
  color: #606266;
  white-space: nowrap;
}

.filter-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.filter-hint {
  display: flex;
  align-items: center;
  gap: 16px;
  margin: 12px 0 16px;
}

.threshold-hint {
  font-size: 13px;
  color: #e6a23c;
  font-weight: 600;
}

.error-block {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 16px;
  padding: 10px 12px;
  border-radius: 4px;
  background: #fef0f0;
  color: #f56c6c;
  font-size: 13px;
}

.summary-cards {
  display: grid;
  grid-template-columns: repeat(6, minmax(0, 1fr));
  gap: 12px;
  margin-bottom: 16px;
}

.summary-card {
  background: #f7f9fc;
  border: 1px solid #ebeef5;
  border-radius: 4px;
  padding: 12px 14px;
}

.summary-label {
  font-size: 12px;
  color: #909399;
  margin-bottom: 6px;
}

.summary-value {
  font-size: 16px;
  font-weight: 600;
  color: #303133;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.over-budget-count {
  color: #e6a23c;
}

.report-table :deep(.row-over-budget) {
  --el-table-tr-bg-color: rgba(230, 162, 60, 0.12);
  background: rgba(230, 162, 60, 0.12) !important;
}

.report-table :deep(.row-over-budget > td.el-table__cell) {
  background-color: rgba(230, 162, 60, 0.12) !important;
}

.report-table :deep(.row-over-budget > td.el-table__cell:first-child) {
  border-left: 3px solid #e6a23c;
}

.report-table :deep(.row-over-budget:hover > td.el-table__cell) {
  background-color: rgba(230, 162, 60, 0.2) !important;
}

.rate-highlight {
  color: #f56c6c;
  font-weight: 600;
}
</style>
