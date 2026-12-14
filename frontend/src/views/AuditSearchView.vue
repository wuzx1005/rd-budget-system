<template>
  <div class="page">
    <div class="card">
      <div class="toolbar audit-toolbar">
        <span class="toolbar-label">项目</span>
        <el-select v-model="filters.projectId" placeholder="全部项目" clearable filterable style="width: 220px">
          <el-option
            v-for="item in projects"
            :key="item.projectId"
            :label="`${item.projectId} ${item.projectName}`"
            :value="item.projectId"
          />
        </el-select>
        <span class="toolbar-label">科目</span>
        <el-select v-model="filters.subjectCode" placeholder="全部科目" clearable filterable style="width: 180px">
          <el-option
            v-for="item in subjects"
            :key="item.subjectCode"
            :label="`${item.subjectCode} ${item.subjectName}`"
            :value="item.subjectCode"
          />
        </el-select>
        <span class="toolbar-label">操作人</span>
        <el-input v-model="filters.operator" placeholder="登录账号" clearable style="width: 140px" />
        <span class="toolbar-label">时间</span>
        <el-date-picker
          v-model="dateRange"
          type="daterange"
          value-format="YYYY-MM-DD"
          start-placeholder="起始日期"
          end-placeholder="结束日期"
          style="width: 260px"
        />
      </div>
      <div class="toolbar audit-toolbar">
        <span class="toolbar-label">类型</span>
        <el-select v-model="filters.adjustType" placeholder="全部类型" clearable style="width: 150px">
          <el-option v-for="item in typeOptions" :key="item" :label="item" :value="item" />
        </el-select>
        <span class="toolbar-label">状态</span>
        <el-select v-model="filters.status" placeholder="全部状态" clearable style="width: 140px">
          <el-option v-for="item in statusOptions" :key="item" :label="item" :value="item" />
        </el-select>
        <el-button type="primary" @click="search">查询</el-button>
        <el-button @click="reset">重置</el-button>
        <span class="text-muted toolbar-right">按操作时间升序展示调整时间线，只读</span>
      </div>

      <el-table v-loading="loading" :data="rows" border>
        <el-table-column type="expand">
          <template #default="{ row }">
            <div class="expand-detail">
              <el-descriptions :column="3" border size="small">
                <el-descriptions-item label="项目">
                  {{ row.projectId }} {{ row.projectName }}
                </el-descriptions-item>
                <el-descriptions-item label="科目">
                  {{ row.subjectCode }} {{ row.subjectName }}
                </el-descriptions-item>
                <el-descriptions-item label="类型">{{ row.adjustType }}</el-descriptions-item>
                <el-descriptions-item label="前金额">¥{{ formatAmount(row.beforeAmount) }}</el-descriptions-item>
                <el-descriptions-item label="变动">{{ signed(row.delta) }}</el-descriptions-item>
                <el-descriptions-item label="后金额">¥{{ formatAmount(row.afterAmount) }}</el-descriptions-item>
                <el-descriptions-item label="原因" :span="2">{{ row.reason }}</el-descriptions-item>
                <el-descriptions-item label="依据单据">{{ row.evidenceDoc || '—' }}</el-descriptions-item>
                <el-descriptions-item label="操作人">{{ row.operator }}</el-descriptions-item>
                <el-descriptions-item label="操作时间">{{ formatDateTime(row.operatedAt) }}</el-descriptions-item>
                <el-descriptions-item label="配对组">{{ row.pairGroup || '—' }}</el-descriptions-item>
                <el-descriptions-item label="审批人">{{ row.approver || '—' }}</el-descriptions-item>
                <el-descriptions-item label="审批时间">{{ formatDateTime(row.approvedAt) }}</el-descriptions-item>
                <el-descriptions-item label="审批意见" :span="2">
                  {{ row.approvalRemark || '—' }}
                </el-descriptions-item>
              </el-descriptions>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="项目" min-width="190" show-overflow-tooltip>
          <template #default="{ row }">{{ row.projectId }} {{ row.projectName }}</template>
        </el-table-column>
        <el-table-column label="科目" width="150">
          <template #default="{ row }">{{ row.subjectCode }} {{ row.subjectName }}</template>
        </el-table-column>
        <el-table-column prop="adjustType" label="类型" width="130" />
        <el-table-column label="前金额" width="125" align="right">
          <template #default="{ row }">¥{{ formatAmount(row.beforeAmount) }}</template>
        </el-table-column>
        <el-table-column label="变动" width="125" align="right">
          <template #default="{ row }">
            <span :class="{ negative: Number(row.delta) < 0 }">{{ signed(row.delta) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="后金额" width="125" align="right">
          <template #default="{ row }">¥{{ formatAmount(row.afterAmount) }}</template>
        </el-table-column>
        <el-table-column prop="reason" label="原因" min-width="180" show-overflow-tooltip />
        <el-table-column prop="operator" label="操作人" width="110" />
        <el-table-column label="操作时间" width="170">
          <template #default="{ row }">{{ formatDateTime(row.operatedAt) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="adjustmentStatusType(row.status)">{{ row.status }}</el-tag>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无审计记录" />
        </template>
      </el-table>

      <div class="pagination">
        <el-pagination
          v-model:current-page="page"
          v-model:page-size="size"
          :page-sizes="[10, 20, 50]"
          :total="total"
          layout="total, sizes, prev, pager, next"
          @current-change="load"
          @size-change="onSizeChange"
        />
      </div>
    </div>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { listProjects } from '../api/projects'
import { listSubjects } from '../api/subjects'
import { listAdjustments } from '../api/adjustments'
import { adjustmentStatusType, formatAmount, formatDateTime } from '../utils/format'

const route = useRoute()
const typeOptions = ['基线修正', '科目调剂', '预算变更']
const statusOptions = ['草稿', '待审批', '已批准', '已驳回']

const projects = ref([])
const subjects = ref([])
const filters = reactive({
  projectId: typeof route.query.projectId === 'string' ? route.query.projectId : '',
  subjectCode: typeof route.query.subjectCode === 'string' ? route.query.subjectCode : '',
  operator: '',
  adjustType: '',
  status: ''
})
const dateRange = ref([])
const rows = ref([])
const total = ref(0)
const page = ref(1)
const size = ref(10)
const loading = ref(false)

function signed(value) {
  const number = Number(value || 0)
  const prefix = number > 0 ? '+' : ''
  return `${prefix}¥${formatAmount(number)}`
}

async function loadOptions() {
  const [projectResult, subjectResult] = await Promise.all([
    listProjects({ page: 1, size: 100 }),
    listSubjects({ enabled: true })
  ])
  projects.value = projectResult.data.items
  subjects.value = subjectResult.data
}

async function load() {
  loading.value = true
  try {
    const params = { page: page.value, size: size.value, order: 'asc' }
    Object.assign(params, {
      projectId: filters.projectId || undefined,
      subjectCode: filters.subjectCode || undefined,
      operator: filters.operator.trim() || undefined,
      adjustType: filters.adjustType || undefined,
      status: filters.status || undefined
    })
    if (dateRange.value?.length === 2) {
      params.from = dateRange.value[0]
      params.to = dateRange.value[1]
    }
    const { data } = await listAdjustments(params)
    rows.value = data.items
    total.value = data.total
  } finally {
    loading.value = false
  }
}

function search() {
  page.value = 1
  load()
}

function reset() {
  filters.projectId = ''
  filters.subjectCode = ''
  filters.operator = ''
  filters.adjustType = ''
  filters.status = ''
  dateRange.value = []
  page.value = 1
  load()
}

function onSizeChange() {
  page.value = 1
  load()
}

onMounted(async () => {
  await loadOptions()
  await load()
})
</script>

<style scoped>
.audit-toolbar {
  flex-wrap: wrap;
}

.expand-detail {
  padding: 8px 16px 16px;
  background: #fafafa;
}

.pagination {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}
</style>
