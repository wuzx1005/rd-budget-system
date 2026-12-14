<template>
  <div class="page">
    <div class="card">
      <div class="toolbar">
        <el-select v-model="filterStatus" placeholder="全部状态" clearable style="width: 160px" @change="search">
          <el-option v-for="item in statusOptions" :key="item" :label="item" :value="item" />
        </el-select>
        <el-button type="primary" @click="search">查询</el-button>
        <el-button @click="reset">重置</el-button>
      </div>

      <el-table v-loading="loading" :data="rows" border>
        <el-table-column label="项目" min-width="200" show-overflow-tooltip>
          <template #default="{ row }">{{ row.projectId }} {{ row.projectName }}</template>
        </el-table-column>
        <el-table-column prop="versionLabel" label="版本" width="90" />
        <el-table-column label="状态" width="110">
          <template #default="{ row }">
            <el-tag :type="budgetStatusType(row.status)">{{ row.status }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="金额合计" width="150" align="right">
          <template #default="{ row }">¥{{ formatAmount(row.totalAmount) }}</template>
        </el-table-column>
        <el-table-column prop="lineCount" label="行数" width="80" align="right" />
        <el-table-column label="创建时间" width="170">
          <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="批准人" width="120">
          <template #default="{ row }">{{ row.approvedBy || '—' }}</template>
        </el-table-column>
        <el-table-column label="批准时间" width="170">
          <template #default="{ row }">{{ formatDateTime(row.approvedAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="140" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openDetail(row)">查看明细</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无预算版本" />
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

    <el-drawer v-model="drawerVisible" size="640px" :title="`预算明细 ${detail?.versionLabel || ''}`">
      <template v-if="detail">
        <el-descriptions :column="2" border>
          <el-descriptions-item label="项目" :span="2">
            {{ detail.projectId }} {{ detail.projectName }}
          </el-descriptions-item>
          <el-descriptions-item label="状态">
            <el-tag :type="budgetStatusType(detail.status)">{{ detail.status }}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="金额合计">
            ¥{{ formatAmount(detail.totalAmount) }}
          </el-descriptions-item>
          <el-descriptions-item label="行数">{{ detail.lineCount }}</el-descriptions-item>
          <el-descriptions-item label="创建时间">{{ formatDateTime(detail.createdAt) }}</el-descriptions-item>
          <el-descriptions-item v-if="detail.lastReturnRemark" label="驳回意见" :span="2">
            <span class="return-remark">{{ detail.lastReturnRemark }}</span>
          </el-descriptions-item>
        </el-descriptions>

        <el-table :data="detail.lines || []" border class="lines" max-height="380">
          <el-table-column prop="subjectCode" label="科目" width="110" />
          <el-table-column prop="phase" label="阶段" width="110" />
          <el-table-column prop="month" label="月份" width="100" />
          <el-table-column prop="bearParty" label="承担方" width="110" />
          <el-table-column label="金额" min-width="120" align="right">
            <template #default="{ row }">¥{{ formatAmount(row.amount) }}</template>
          </el-table-column>
          <template #empty>
            <el-empty description="暂无明细" />
          </template>
        </el-table>

        <div v-if="canReview && detail.status === '会审中'" class="drawer-footer">
          <el-button type="danger" plain :loading="acting" @click="reject">驳回</el-button>
          <el-button type="primary" :loading="acting" @click="approve">批准</el-button>
        </div>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  approveVersion,
  getVersion,
  listReviewVersions,
  returnVersion
} from '../api/budgets'
import { useUserStore } from '../stores/user'
import { budgetStatusType, formatAmount, formatDateTime } from '../utils/format'

const userStore = useUserStore()
const statusOptions = ['草稿', '会审中', '已批准', '已冻结']
const filterStatus = ref('会审中')
const rows = ref([])
const total = ref(0)
const page = ref(1)
const size = ref(10)
const loading = ref(false)
const drawerVisible = ref(false)
const detail = ref(null)
const acting = ref(false)

const canReview = computed(() => ['ADMIN', 'FIN_LEAD'].includes(userStore.roleCode))

async function load() {
  loading.value = true
  try {
    const params = { page: page.value, size: size.value }
    if (filterStatus.value) {
      params.status = filterStatus.value
    }
    const { data } = await listReviewVersions(params)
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
  filterStatus.value = '会审中'
  page.value = 1
  load()
}

function onSizeChange() {
  page.value = 1
  load()
}

async function openDetail(row) {
  const { data } = await getVersion(row.id)
  detail.value = data
  drawerVisible.value = true
}

async function approve() {
  let remark = ''
  try {
    const result = await ElMessageBox.prompt('批准意见（可选）', '批准预算', {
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
    const { data } = await approveVersion(detail.value.id, remark)
    detail.value = data
    ElMessage({ message: '已批准，版本进入冻结', type: 'success', duration: 2000 })
    drawerVisible.value = false
    await load()
  } finally {
    acting.value = false
  }
}

async function reject() {
  let remark = ''
  try {
    const result = await ElMessageBox.prompt('请输入驳回原因（必填）', '驳回预算', {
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
    const { data } = await returnVersion(detail.value.id, remark)
    detail.value = data
    ElMessage({ message: '已驳回至草稿', type: 'success', duration: 2000 })
    drawerVisible.value = false
    await load()
  } finally {
    acting.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.pagination {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}

.lines {
  margin-top: 16px;
}

.return-remark {
  color: #f56c6c;
}

.drawer-footer {
  display: flex;
  justify-content: flex-end;
  gap: 12px;
  margin-top: 24px;
}
</style>
