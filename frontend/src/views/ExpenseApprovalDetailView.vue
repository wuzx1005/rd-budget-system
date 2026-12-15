<template>
  <div class="page">
    <div v-loading="loading" class="card">
      <div class="toolbar">
        <span class="card-title no-margin">费用审批</span>
        <el-button class="toolbar-right" @click="router.push('/expenses/approval')">返回列表</el-button>
      </div>

      <template v-if="detail">
        <BalancePanel
          :balance="detail.balance"
          :loading="loading"
          :error="balanceError"
          @retry="loadDetail"
          @open-detail="drawerVisible = true"
        />

        <el-alert
          v-if="showInsufficientAlert"
          type="warning"
          :closable="false"
          show-icon
          class="insufficient-alert"
        >
          <div class="alert-content">
            <div>
              科目余额不足：{{ detail.subjectName }}（{{ detail.subjectCode }}）｜
              可用余额（不含本申请）：¥{{ formatAmount(detail.availableExcludingSelf) }}｜
              本次申请额：¥{{ formatAmount(detail.amount) }}｜
              缺口金额：<span class="negative gap-text">¥{{ formatAmount(detail.gap) }}</span>
            </div>
            <div class="alert-links">
              <el-link type="primary" :underline="false" @click="remediate('科目调剂')">科目调剂</el-link>
              <el-link type="primary" :underline="false" @click="remediate('预算变更')">预算变更</el-link>
            </div>
          </div>
        </el-alert>

        <el-descriptions :column="2" border class="detail-descriptions">
          <el-descriptions-item label="单号">{{ detail.requestId }}</el-descriptions-item>
          <el-descriptions-item label="状态">
            <el-tag :type="expenseStatusType(detail.status)">{{ detail.status }}</el-tag>
            <el-tag v-if="detail.insufficientFlag" type="warning" class="status-tag">
              {{ INSUFFICIENT_LABEL }}
            </el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="项目" :span="2">
            {{ detail.projectId }} {{ detail.projectName }}
          </el-descriptions-item>
          <el-descriptions-item label="科目">{{ detail.subjectName }}（{{ detail.subjectCode }}）</el-descriptions-item>
          <el-descriptions-item label="申请金额">
            <span class="amount">¥{{ formatAmount(detail.amount) }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="申请人">{{ detail.applicant }}</el-descriptions-item>
          <el-descriptions-item label="部门">{{ detail.dept }}</el-descriptions-item>
          <el-descriptions-item label="申请备注" :span="2">{{ detail.remark || '—' }}</el-descriptions-item>
          <el-descriptions-item label="创建时间">{{ formatDateTime(detail.createdAt) }}</el-descriptions-item>
          <el-descriptions-item label="审批时间">{{ formatDateTime(detail.approvedAt) }}</el-descriptions-item>
          <el-descriptions-item label="核销时间">{{ formatDateTime(detail.paidAt) }}</el-descriptions-item>
          <el-descriptions-item label="审批人">{{ detail.approver || '—' }}</el-descriptions-item>
          <el-descriptions-item label="核销人">{{ detail.paidBy || '—' }}</el-descriptions-item>
          <el-descriptions-item label="审批意见" :span="2">{{ detail.approvalRemark || '—' }}</el-descriptions-item>
        </el-descriptions>

        <div class="actions">
          <template v-if="canApprove">
            <template v-if="detail.status === '提交待审'">
              <el-button type="danger" plain :loading="acting" @click="reject">驳回</el-button>
              <el-button type="primary" :loading="acting" @click="approve">批准</el-button>
            </template>
            <el-button
              v-else-if="detail.status === '审批通过占用'"
              type="primary"
              :loading="acting"
              @click="pay"
            >
              支付核销
            </el-button>
          </template>
          <span v-else class="text-muted">只读查看</span>
        </div>
      </template>
      <el-empty v-else-if="!loading" :description="errorMessage || '费用申请不存在'" />
    </div>

    <BalanceDrilldownDrawer
      v-model="drawerVisible"
      :project-id="detail?.projectId || ''"
      :subject-code="detail?.subjectCode || ''"
      :subject-name="detail?.subjectName || ''"
    />
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import BalancePanel from '../components/BalancePanel.vue'
import BalanceDrilldownDrawer from '../components/BalanceDrilldownDrawer.vue'
import {
  approveExpense,
  getExpense,
  payExpense,
  rejectExpense
} from '../api/expenses'
import { useUserStore } from '../stores/user'
import {
  INSUFFICIENT_LABEL,
  expenseStatusType,
  formatAmount,
  formatDateTime
} from '../utils/format'
import { buildRemediationLocation } from '../utils/remediation'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
const requestId = computed(() => Number(route.params.requestId))

const detail = ref(null)
const loading = ref(false)
const balanceError = ref('')
const errorMessage = ref('')
const acting = ref(false)
const drawerVisible = ref(false)

const canApprove = computed(() => ['ADMIN', 'FIN_LEAD'].includes(userStore.roleCode))
const showInsufficientAlert = computed(() => {
  if (!detail.value) {
    return false
  }
  return Boolean(detail.value.insufficientFlag) || Number(detail.value.gap || 0) > 0
})

async function loadDetail() {
  loading.value = true
  balanceError.value = ''
  errorMessage.value = ''
  try {
    const { data } = await getExpense(requestId.value)
    detail.value = data
  } catch (error) {
    detail.value = null
    errorMessage.value = error.response?.data?.message || '加载失败'
    balanceError.value = errorMessage.value
  } finally {
    loading.value = false
  }
}

async function approve() {
  let remark = ''
  try {
    const result = await ElMessageBox.prompt('审批意见（可选）', '批准申请', {
      confirmButtonText: '批准',
      cancelButtonText: '取消',
      inputType: 'textarea',
      inputPlaceholder: '选填，最多 500 字',
      inputValidator: (value) => (!value || value.trim().length <= 500) || '审批意见不超过 500 字'
    })
    remark = result.value ? result.value.trim() : ''
  } catch (error) {
    return
  }
  acting.value = true
  try {
    await approveExpense(requestId.value, remark)
    ElMessage({ message: '已批准', type: 'success', duration: 2000 })
    await loadDetail()
  } catch (error) {
    await loadDetail()
  } finally {
    acting.value = false
  }
}

async function reject() {
  let remark = ''
  try {
    const result = await ElMessageBox.prompt('请输入驳回原因（必填，1–500 字）', '驳回申请', {
      confirmButtonText: '驳回',
      cancelButtonText: '取消',
      inputType: 'textarea',
      inputValidator: (value) => {
        if (!value || !value.trim()) {
          return '驳回原因不能为空'
        }
        if (value.trim().length > 500) {
          return '驳回原因不超过 500 字'
        }
        return true
      }
    })
    remark = result.value.trim()
  } catch (error) {
    return
  }
  acting.value = true
  try {
    await rejectExpense(requestId.value, remark)
    ElMessage({ message: '已驳回', type: 'success', duration: 2000 })
    await loadDetail()
  } catch (error) {
    await loadDetail()
  } finally {
    acting.value = false
  }
}

async function pay() {
  let remark = ''
  try {
    const result = await ElMessageBox.prompt('支付核销备注（可选）', '支付核销', {
      confirmButtonText: '确认核销',
      cancelButtonText: '取消',
      inputType: 'textarea',
      inputPlaceholder: '选填，最多 500 字',
      inputValidator: (value) => (!value || value.trim().length <= 500) || '备注不超过 500 字'
    })
    remark = result.value ? result.value.trim() : ''
  } catch (error) {
    return
  }
  acting.value = true
  try {
    await payExpense(requestId.value, remark)
    ElMessage({ message: '已支付核销', type: 'success', duration: 2000 })
    await loadDetail()
  } catch (error) {
    await loadDetail()
  } finally {
    acting.value = false
  }
}

function remediate(type) {
  if (!detail.value) {
    return
  }
  router.push(buildRemediationLocation(type, detail.value.projectId, detail.value.subjectCode))
}

onMounted(loadDetail)
</script>

<style scoped>
.no-margin {
  margin-bottom: 0;
}

.insufficient-alert {
  margin-bottom: 16px;
}

.alert-content {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}

.alert-links {
  display: flex;
  gap: 16px;
}

.gap-text {
  font-weight: 700;
}

.detail-descriptions {
  margin-top: 4px;
}

.status-tag {
  margin-left: 8px;
}

.actions {
  display: flex;
  justify-content: flex-end;
  align-items: center;
  gap: 12px;
  margin-top: 20px;
}
</style>
