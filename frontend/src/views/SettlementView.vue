<template>
  <div class="page">
    <div class="card">
      <div class="card-title">EWP 项目</div>
      <el-table v-loading="projectsLoading" :data="ewpProjects" border>
        <el-table-column prop="projectId" label="项目编号" width="110" />
        <el-table-column prop="projectName" label="项目名称" min-width="180" show-overflow-tooltip />
        <el-table-column prop="currentNode" label="当前节点" width="110" />
        <el-table-column label="项目状态" width="120">
          <template #default="{ row }">
            <el-tag :type="projectStatusType(row.status)" size="small">{{ row.status }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="最新结算单" width="120">
          <template #default="{ row }">
            <span v-if="row.latestSettlementId">#{{ row.latestSettlementId }}</span>
            <span v-else class="text-muted">—</span>
          </template>
        </el-table-column>
        <el-table-column label="最新结余" width="140" align="right">
          <template #default="{ row }">
            <span
              v-if="row.latestBalance !== null && row.latestBalance !== undefined"
              class="amount"
              :class="{ negative: Number(row.latestBalance) < 0 }"
            >
              ¥{{ formatAmount(row.latestBalance) }}
            </span>
            <span v-else class="text-muted">—</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" min-width="230">
          <template #default="{ row }">
            <el-button
              v-if="canMarkPending(row)"
              type="primary"
              link
              :loading="actionKey === `pending-${row.projectId}`"
              :disabled="Boolean(actionKey)"
              @click="markPending(row)"
            >
              标记待结算
            </el-button>
            <el-button
              v-if="row.status === '待结算'"
              type="primary"
              link
              :loading="actionKey === `generate-${row.projectId}`"
              :disabled="Boolean(actionKey)"
              @click="generate(row)"
            >
              生成结算单
            </el-button>
            <template v-if="row.status === '已结算'">
              <el-button
                type="primary"
                link
                :disabled="!row.latestSettlementId"
                @click="openDetailById(row.latestSettlementId)"
              >
                查看明细
              </el-button>
              <el-button
                type="warning"
                link
                :disabled="!row.latestSettlementId"
                @click="openReopen(row)"
              >
                重开结算
              </el-button>
            </template>
            <span v-if="!hasAction(row)" class="text-muted">—</span>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无 EWP 项目">
            <div class="text-muted">请先在项目管理将项目当前节点设为 EWP</div>
          </el-empty>
        </template>
      </el-table>
    </div>

    <div class="card">
      <div class="toolbar">
        <div class="card-title records-title">结算单记录</div>
        <div class="toolbar-right filter-box">
          <span class="text-muted">项目筛选</span>
          <el-select
            v-model="projectFilter"
            clearable
            placeholder="全部项目"
            style="width: 260px"
            @change="onFilterChange"
          >
            <el-option
              v-for="project in projects"
              :key="project.projectId"
              :label="`${project.projectId} ${project.projectName}`"
              :value="project.projectId"
            />
          </el-select>
        </div>
      </div>

      <el-table v-loading="recordsLoading" :data="settlements" border>
        <el-table-column label="结算单号" width="100">
          <template #default="{ row }">#{{ row.settlementId }}</template>
        </el-table-column>
        <el-table-column label="项目" min-width="170" show-overflow-tooltip>
          <template #default="{ row }">{{ row.projectId }} {{ row.projectName }}</template>
        </el-table-column>
        <el-table-column label="预算总额" width="130" align="right">
          <template #default="{ row }">¥{{ formatAmount(row.budgetTotal) }}</template>
        </el-table-column>
        <el-table-column label="调整累计" width="130" align="right">
          <template #default="{ row }">
            <span :class="{ negative: Number(row.adjustmentTotal) < 0 }">
              {{ signedAmount(row.adjustmentTotal) }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="实际发生" width="130" align="right">
          <template #default="{ row }">¥{{ formatAmount(row.actualTotal) }}</template>
        </el-table-column>
        <el-table-column label="结余" min-width="170" align="right">
          <template #default="{ row }">
            <span class="amount" :class="{ negative: Number(row.balance) < 0 }">
              ¥{{ formatAmount(row.balance) }}
            </span>
            <el-tag v-if="Number(row.balance) < 0" type="danger" size="small" class="overspend-tag">
              超支 ¥{{ formatAmount(Math.abs(Number(row.balance))) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="createdBy" label="生成人" width="100" />
        <el-table-column label="生成时间" width="150">
          <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="生效状态" width="100">
          <template #default="{ row }">
            <el-tag :type="recordState(row).type" size="small">{{ recordState(row).label }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="100" fixed="right">
          <template #default="{ row }">
            <el-button type="primary" link @click="openDetailById(row.settlementId)">查看明细</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无结算单记录" />
        </template>
      </el-table>

      <div class="pagination-row">
        <el-pagination
          v-model:current-page="page"
          v-model:page-size="size"
          :page-sizes="[10, 20, 50]"
          :total="total"
          layout="total, sizes, prev, pager, next"
          @current-change="loadSettlements"
          @size-change="onSizeChange"
        />
      </div>
    </div>

    <SettlementDetailDrawer
      v-model="drawerVisible"
      :settlement="drawerSettlement"
      :loading="drawerLoading"
      @reopen="openReopenFromSettlement"
    />

    <el-dialog v-model="reopenDialog.visible" title="重开结算" width="480px">
      <div class="reopen-tip">
        重开后项目状态将恢复为「进行中」，预算与调整重新可编辑；历史结算单保留留痕。
      </div>
      <el-form label-width="90px">
        <el-form-item label="重开说明">
          <el-input
            v-model="reopenDialog.remark"
            type="textarea"
            :rows="3"
            maxlength="500"
            show-word-limit
            placeholder="可选，最多 500 字"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="reopenDialog.submitting" @click="reopenDialog.visible = false">取消</el-button>
        <el-button type="warning" :loading="reopenDialog.submitting" @click="submitReopen">确认重开</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { listProjects } from '../api/projects'
import {
  createSettlement,
  getSettlement,
  listEwpProjects,
  listSettlements,
  markPendingSettlement,
  reopenSettlement
} from '../api/settlements'
import SettlementDetailDrawer from '../components/SettlementDetailDrawer.vue'
import { formatAmount, formatDateTime, projectStatusType } from '../utils/format'

const MARKABLE_STATUSES = ['立项完成', '开发中', '进行中']

const projects = ref([])
const ewpProjects = ref([])
const projectsLoading = ref(false)
const settlements = ref([])
const recordsLoading = ref(false)
const total = ref(0)
const page = ref(1)
const size = ref(10)
const projectFilter = ref('')
const actionKey = ref('')

const drawerVisible = ref(false)
const drawerSettlement = ref(null)
const drawerLoading = ref(false)

const reopenDialog = reactive({
  visible: false,
  settlementId: null,
  remark: '',
  submitting: false
})

function signedAmount(value) {
  const number = Number(value ?? 0)
  const prefix = number > 0 ? '+' : number < 0 ? '-' : ''
  return `${prefix}¥${formatAmount(Math.abs(number))}`
}

function recordState(row) {
  if (row.effective) {
    return { label: '生效中', type: 'success' }
  }
  if (row.projectStatus === '已结算') {
    return { label: '历史', type: 'info' }
  }
  return { label: '已重开', type: 'warning' }
}

function canMarkPending(row) {
  return MARKABLE_STATUSES.includes(row.status) && row.currentNode === 'EWP'
}

function hasAction(row) {
  return canMarkPending(row) || row.status === '待结算' || row.status === '已结算'
}

async function loadProjects() {
  const { data } = await listProjects({ page: 1, size: 100 })
  projects.value = data.items || []
}

async function loadEwpProjects() {
  projectsLoading.value = true
  try {
    const { data } = await listEwpProjects()
    ewpProjects.value = data.items || []
  } finally {
    projectsLoading.value = false
  }
}

async function loadSettlements() {
  recordsLoading.value = true
  try {
    const params = { page: page.value, size: size.value }
    if (projectFilter.value) {
      params.projectId = projectFilter.value
    }
    const { data } = await listSettlements(params)
    settlements.value = data.items || []
    total.value = data.total || 0
  } finally {
    recordsLoading.value = false
  }
}

function onFilterChange() {
  page.value = 1
  loadSettlements()
}

function onSizeChange() {
  page.value = 1
  loadSettlements()
}

async function refreshAll() {
  await Promise.all([loadEwpProjects(), loadSettlements()])
}

async function markPending(row) {
  try {
    await ElMessageBox.confirm(
      `确认将项目 ${row.projectId} 标记为待结算？标记后预算与调整将被冻结，需先重开结算才能恢复。`,
      '标记待结算',
      { type: 'warning', confirmButtonText: '确认标记', cancelButtonText: '取消' }
    )
  } catch (error) {
    return
  }
  actionKey.value = `pending-${row.projectId}`
  try {
    await markPendingSettlement(row.projectId)
    ElMessage({ message: '已标记待结算', type: 'success', duration: 2000 })
    await refreshAll()
  } finally {
    actionKey.value = ''
  }
}

async function generate(row) {
  try {
    await ElMessageBox.confirm(
      `确认生成项目 ${row.projectId} 的结算单？生成后项目状态将变为已结算，预算与调整持续锁定。`,
      '生成结算单',
      { type: 'warning', confirmButtonText: '确认生成', cancelButtonText: '取消' }
    )
  } catch (error) {
    return
  }
  actionKey.value = `generate-${row.projectId}`
  try {
    const { data } = await createSettlement(row.projectId)
    ElMessage({ message: '结算单已生成', type: 'success', duration: 2000 })
    await refreshAll()
    drawerSettlement.value = data
    drawerVisible.value = true
  } finally {
    actionKey.value = ''
  }
}

async function openDetailById(settlementId) {
  if (!settlementId) {
    return
  }
  drawerSettlement.value = null
  drawerVisible.value = true
  drawerLoading.value = true
  try {
    const { data } = await getSettlement(settlementId)
    drawerSettlement.value = data
  } catch (error) {
    drawerVisible.value = false
  } finally {
    drawerLoading.value = false
  }
}

function openReopenTarget(settlementId) {
  if (!settlementId) {
    return
  }
  reopenDialog.settlementId = settlementId
  reopenDialog.remark = ''
  reopenDialog.visible = true
}

function openReopen(row) {
  openReopenTarget(row.latestSettlementId)
}

function openReopenFromSettlement(settlement) {
  openReopenTarget(settlement?.settlementId)
}

async function submitReopen() {
  if (!reopenDialog.settlementId || reopenDialog.submitting) {
    return
  }
  reopenDialog.submitting = true
  try {
    await reopenSettlement(reopenDialog.settlementId, reopenDialog.remark.trim())
    ElMessage({ message: '已重开结算，项目状态恢复为进行中', type: 'success', duration: 2000 })
    reopenDialog.visible = false
    const reopenedId = reopenDialog.settlementId
    await refreshAll()
    if (drawerVisible.value && drawerSettlement.value?.settlementId === reopenedId) {
      drawerLoading.value = true
      try {
        const { data } = await getSettlement(reopenedId)
        drawerSettlement.value = data
      } finally {
        drawerLoading.value = false
      }
    }
  } finally {
    reopenDialog.submitting = false
  }
}

onMounted(async () => {
  await Promise.all([loadProjects(), loadEwpProjects(), loadSettlements()])
})
</script>

<style scoped>
.records-title {
  margin-bottom: 0;
}

.filter-box {
  display: flex;
  align-items: center;
  gap: 8px;
}

.overspend-tag {
  margin-left: 6px;
}

.pagination-row {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}

.reopen-tip {
  margin-bottom: 16px;
  padding: 10px 12px;
  background: #fdf6ec;
  color: #b88230;
  border-radius: 4px;
  font-size: 13px;
  line-height: 1.6;
}
</style>
