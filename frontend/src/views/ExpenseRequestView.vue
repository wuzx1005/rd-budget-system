<template>
  <div class="page">
    <div class="card">
      <div class="toolbar filters">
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
        <el-select v-model="filters.subjectCode" placeholder="全部科目" clearable filterable style="width: 200px">
          <el-option
            v-for="item in subjects"
            :key="item.subjectCode"
            :label="`${item.subjectCode} ${item.subjectName}`"
            :value="item.subjectCode"
          />
        </el-select>
        <span class="toolbar-label">状态</span>
        <el-select v-model="filters.status" placeholder="全部状态" clearable style="width: 150px">
          <el-option v-for="item in statusOptions" :key="item" :label="item" :value="item" />
        </el-select>
        <el-date-picker
          v-model="dateRange"
          type="daterange"
          range-separator="至"
          start-placeholder="开始日期"
          end-placeholder="结束日期"
          value-format="YYYY-MM-DD"
          style="width: 260px"
        />
        <el-button type="primary" @click="search">查询</el-button>
        <el-button @click="reset">重置</el-button>
        <el-button type="primary" class="toolbar-right" @click="goCreate">新建申请</el-button>
      </div>

      <el-skeleton v-if="loading && rows.length === 0" :rows="5" animated />
      <el-table v-else v-loading="loading" :data="rows" border>
        <el-table-column prop="requestId" label="单号" width="80" />
        <el-table-column label="项目" min-width="200" show-overflow-tooltip>
          <template #default="{ row }">{{ row.projectId }} {{ row.projectName }}</template>
        </el-table-column>
        <el-table-column label="科目" width="150">
          <template #default="{ row }">{{ row.subjectCode }} {{ row.subjectName }}</template>
        </el-table-column>
        <el-table-column label="申请额" width="130" align="right">
          <template #default="{ row }">¥{{ formatAmount(row.amount) }}</template>
        </el-table-column>
        <el-table-column prop="applicant" label="申请人" width="100" />
        <el-table-column prop="dept" label="部门" width="120" show-overflow-tooltip />
        <el-table-column label="提交时间" width="170">
          <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="130">
          <template #default="{ row }">
            <el-tag :type="expenseStatusType(row.status)">{{ row.status }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="余额标记" width="150">
          <template #default="{ row }">
            <el-tag v-if="row.insufficientFlag" type="warning">{{ INSUFFICIENT_LABEL }}</el-tag>
            <span v-else class="text-muted">—</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="220" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="goDetail(row)">详情</el-button>
            <el-button v-if="canEditOrSubmit(row)" link type="primary" @click="goEdit(row)">编辑</el-button>
            <el-button v-if="canEditOrSubmit(row)" link type="primary" @click="submitRow(row)">提交</el-button>
            <el-button v-if="canVoid(row)" link type="danger" @click="voidRow(row)">作废</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无费用申请">
            <el-button type="primary" @click="goCreate">新建申请</el-button>
          </el-empty>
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
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { listExpenses, submitExpense, voidExpense } from '../api/expenses'
import { listProjects } from '../api/projects'
import { listSubjects } from '../api/subjects'
import { useUserStore } from '../stores/user'
import {
  INSUFFICIENT_LABEL,
  expenseStatusType,
  formatAmount,
  formatDateTime
} from '../utils/format'

const statusOptions = ['草稿', '提交待审', '审批通过占用', '已支付核销', '已驳回', '已作废']
const router = useRouter()
const userStore = useUserStore()

const projects = ref([])
const subjects = ref([])
const filters = reactive({ projectId: '', subjectCode: '', status: '' })
const dateRange = ref([])
const rows = ref([])
const total = ref(0)
const page = ref(1)
const size = ref(10)
const loading = ref(false)

function isOwnerOrAdmin(row) {
  return userStore.roleCode === 'ADMIN' || row.applicant === userStore.user?.username
}

function canEditOrSubmit(row) {
  return row.status === '草稿' && isOwnerOrAdmin(row)
}

function canVoid(row) {
  return ['草稿', '提交待审', '审批通过占用'].includes(row.status) && isOwnerOrAdmin(row)
}

async function loadOptions() {
  const [projectResponse, subjectResponse] = await Promise.all([
    listProjects({ page: 1, size: 100 }),
    listSubjects()
  ])
  projects.value = projectResponse.data.items
  subjects.value = subjectResponse.data
}

async function load() {
  loading.value = true
  try {
    const params = { page: page.value, size: size.value }
    if (filters.projectId) {
      params.projectId = filters.projectId
    }
    if (filters.subjectCode) {
      params.subjectCode = filters.subjectCode
    }
    if (filters.status) {
      params.status = filters.status
    }
    if (dateRange.value && dateRange.value.length === 2) {
      params.from = dateRange.value[0]
      params.to = dateRange.value[1]
    }
    const { data } = await listExpenses(params)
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
  filters.status = ''
  dateRange.value = []
  page.value = 1
  load()
}

function onSizeChange() {
  page.value = 1
  load()
}

function goCreate() {
  router.push('/expenses/new')
}

function goDetail(row) {
  router.push(`/expenses/${row.requestId}`)
}

function goEdit(row) {
  router.push(`/expenses/${row.requestId}/edit`)
}

async function submitRow(row) {
  try {
    const { data } = await submitExpense(row.requestId)
    if (data.insufficientFlag) {
      ElMessage({ message: '已提交并标记：余额不足-待补救', type: 'warning', duration: 4000 })
    } else {
      ElMessage({ message: '已提交', type: 'success', duration: 2000 })
    }
    await load()
  } catch (error) {
    await load()
  }
}

async function voidRow(row) {
  let remark = ''
  try {
    const result = await ElMessageBox.prompt('作废备注（可选）', '作废申请', {
      confirmButtonText: '确认作废',
      cancelButtonText: '取消',
      inputType: 'textarea',
      inputPlaceholder: '选填，最多 500 字',
      inputValidator: (value) => (!value || value.trim().length <= 500) || '备注不超过 500 字'
    })
    remark = result.value ? result.value.trim() : ''
  } catch (error) {
    return
  }
  try {
    await voidExpense(row.requestId, remark)
    ElMessage({ message: '已作废', type: 'success', duration: 2000 })
    await load()
  } catch (error) {
    await load()
  }
}

onMounted(async () => {
  await loadOptions()
  await load()
})
</script>

<style scoped>
.filters {
  flex-wrap: wrap;
}

.pagination {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}
</style>
