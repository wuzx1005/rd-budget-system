<template>
  <div class="page">
    <div class="card">
      <div class="toolbar">
        <span class="toolbar-label">状态</span>
        <el-select v-model="filters.status" placeholder="全部状态" clearable style="width: 140px">
          <el-option v-for="item in statusOptions" :key="item" :label="item" :value="item" />
        </el-select>
        <span class="toolbar-label">项目</span>
        <el-select v-model="filters.projectId" placeholder="全部项目" clearable filterable style="width: 240px">
          <el-option
            v-for="item in projects"
            :key="item.projectId"
            :label="`${item.projectId} ${item.projectName}`"
            :value="item.projectId"
          />
        </el-select>
        <span class="toolbar-label">类型</span>
        <el-select v-model="filters.adjustType" placeholder="全部类型" clearable style="width: 150px">
          <el-option v-for="item in typeOptions" :key="item" :label="item" :value="item" />
        </el-select>
        <el-button type="primary" @click="search">查询</el-button>
        <el-button @click="reset">重置</el-button>
      </div>

      <el-table v-loading="loading" :data="rows" border @row-click="openDetail">
        <el-table-column label="项目" min-width="200" show-overflow-tooltip>
          <template #default="{ row }">{{ row.projectId }} {{ row.projectName }}</template>
        </el-table-column>
        <el-table-column prop="adjustType" label="类型" width="130" />
        <el-table-column label="科目" width="150">
          <template #default="{ row }">{{ row.subjectCode }} {{ row.subjectName }}</template>
        </el-table-column>
        <el-table-column label="变动额" width="130" align="right">
          <template #default="{ row }">
            <span :class="{ negative: Number(row.delta) < 0 }">{{ signed(row.delta) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="operator" label="发起人" width="110" />
        <el-table-column label="发起时间" width="170">
          <template #default="{ row }">{{ formatDateTime(row.operatedAt) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="adjustmentStatusType(row.status)">{{ row.status }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="100" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click.stop="openDetail(row)">详情</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无调整申请" />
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

    <el-drawer v-model="drawerVisible" size="720px" title="调整详情">
      <template v-if="detail">
        <el-descriptions :column="2" border>
          <el-descriptions-item label="项目" :span="2">
            {{ detail.projectId }} {{ detail.projectName }}
          </el-descriptions-item>
          <el-descriptions-item label="类型">{{ detail.requestType }}</el-descriptions-item>
          <el-descriptions-item label="状态">
            <el-tag :type="adjustmentStatusType(detail.status)">{{ detail.status }}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="变动合计">{{ signed(detail.totalDelta) }}</el-descriptions-item>
          <el-descriptions-item label="配对组">{{ detail.pairGroup || '—' }}</el-descriptions-item>
          <el-descriptions-item v-if="detail.records[0]?.approvalRemark" label="审批意见" :span="2">
            {{ detail.records[0].approvalRemark }}
          </el-descriptions-item>
        </el-descriptions>

        <el-table :data="detail.records" border class="records">
          <el-table-column label="科目" width="140">
            <template #default="{ row }">{{ row.subjectCode }} {{ row.subjectName }}</template>
          </el-table-column>
          <el-table-column prop="adjustType" label="类型" width="120" />
          <el-table-column label="前金额" width="120" align="right">
            <template #default="{ row }">¥{{ formatAmount(row.beforeAmount) }}</template>
          </el-table-column>
          <el-table-column label="变动" width="120" align="right">
            <template #default="{ row }">
              <span :class="{ negative: Number(row.delta) < 0 }">{{ signed(row.delta) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="后金额" width="120" align="right">
            <template #default="{ row }">¥{{ formatAmount(row.afterAmount) }}</template>
          </el-table-column>
          <el-table-column prop="reason" label="调整原因" min-width="180" show-overflow-tooltip />
          <el-table-column label="依据单据" width="150" show-overflow-tooltip>
            <template #default="{ row }">{{ row.evidenceDoc || '—' }}</template>
          </el-table-column>
        </el-table>

        <el-alert
          v-if="conservationText"
          class="conservation"
          type="info"
          :closable="false"
          show-icon
          :title="conservationText"
        />

        <div v-if="canAct" class="drawer-footer">
          <el-button type="danger" plain :loading="acting" @click="reject">驳回</el-button>
          <el-button type="primary" :loading="acting" @click="approve">批准</el-button>
        </div>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { listProjects } from '../api/projects'
import {
  approveAdjustment,
  getAdjustment,
  listAdjustments,
  rejectAdjustment
} from '../api/adjustments'
import { useUserStore } from '../stores/user'
import { adjustmentStatusType, formatAmount, formatDateTime } from '../utils/format'

const statusOptions = ['草稿', '待审批', '已批准', '已驳回']
const typeOptions = ['基线修正', '科目调剂', '预算变更']

const userStore = useUserStore()
const filters = reactive({ status: '待审批', projectId: '', adjustType: '' })
const projects = ref([])
const rows = ref([])
const total = ref(0)
const page = ref(1)
const size = ref(10)
const loading = ref(false)
const drawerVisible = ref(false)
const detail = ref(null)
const acting = ref(false)

const canAct = computed(
  () => ['ADMIN', 'FIN_LEAD'].includes(userStore.roleCode) && detail.value?.status === '待审批'
)

const conservationText = computed(() => {
  if (!detail.value || !detail.value.pairGroup) {
    return ''
  }
  return `守恒校验：Σdelta = ${formatAmount(detail.value.totalDelta)}`
})

function signed(value) {
  const number = Number(value || 0)
  const prefix = number > 0 ? '+' : ''
  return `${prefix}¥${formatAmount(number)}`
}

async function loadProjects() {
  const { data } = await listProjects({ page: 1, size: 100 })
  projects.value = data.items
}

async function load() {
  loading.value = true
  try {
    const params = { page: page.value, size: size.value }
    if (filters.status) {
      params.status = filters.status
    }
    if (filters.projectId) {
      params.projectId = filters.projectId
    }
    if (filters.adjustType) {
      params.adjustType = filters.adjustType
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
  filters.status = '待审批'
  filters.projectId = ''
  filters.adjustType = ''
  page.value = 1
  load()
}

async function openDetail(row) {
  const { data } = await getAdjustment(row.adjustId)
  detail.value = data
  drawerVisible.value = true
}

async function approve() {
  let remark = ''
  try {
    const result = await ElMessageBox.prompt('审批意见（可选）', '批准调整', {
      confirmButtonText: '批准',
      cancelButtonText: '取消',
      inputType: 'textarea'
    })
    remark = result.value || ''
  } catch (error) {
    return
  }
  acting.value = true
  try {
    await approveAdjustment(detail.value.records[0].adjustId, remark)
    ElMessage({ message: '已批准调整', type: 'success', duration: 2000 })
    drawerVisible.value = false
    await load()
  } finally {
    acting.value = false
  }
}

async function reject() {
  let remark = ''
  try {
    const result = await ElMessageBox.prompt('请输入驳回原因（必填）', '驳回调整', {
      confirmButtonText: '驳回',
      cancelButtonText: '取消',
      inputType: 'textarea',
      inputValidator: (value) => (value && value.trim() ? true : '驳回原因不能为空')
    })
    remark = result.value.trim()
  } catch (error) {
    return
  }
  acting.value = true
  try {
    await rejectAdjustment(detail.value.records[0].adjustId, remark)
    ElMessage({ message: '已驳回调整', type: 'success', duration: 2000 })
    drawerVisible.value = false
    await load()
  } finally {
    acting.value = false
  }
}

function onSizeChange() {
  page.value = 1
  load()
}

onMounted(async () => {
  await loadProjects()
  await load()
})
</script>

<style scoped>
.pagination {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}

.records {
  margin-top: 16px;
}

.conservation {
  margin-top: 16px;
}

.drawer-footer {
  display: flex;
  justify-content: flex-end;
  gap: 12px;
  margin-top: 24px;
}
</style>
