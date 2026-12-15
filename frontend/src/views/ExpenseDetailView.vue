<template>
  <div class="page">
    <div v-loading="loading" class="card">
      <div class="toolbar">
        <span class="card-title no-margin">费用申请详情</span>
        <el-button class="toolbar-right" @click="router.push('/expenses')">返回列表</el-button>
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

        <div v-if="ownOrAdmin" class="actions">
          <template v-if="detail.status === '草稿'">
            <el-button @click="router.push(`/expenses/${detail.requestId}/edit`)">编辑</el-button>
            <el-button type="primary" :loading="acting" @click="submitFromDetail">提交申请</el-button>
            <el-button type="danger" plain :loading="acting" @click="voidRequest">作废</el-button>
          </template>
          <template v-else-if="['提交待审', '审批通过占用'].includes(detail.status)">
            <el-button type="danger" plain :loading="acting" @click="voidRequest">作废</el-button>
          </template>
        </div>
      </template>
      <el-empty v-else-if="!loading" :description="errorMessage || '费用申请不存在'" />
    </div>

    <InsufficientBalanceDialog
      v-model="dialogVisible"
      :subject-name="detail?.subjectName || ''"
      :subject-code="detail?.subjectCode || ''"
      :available="dialogAvailable"
      :amount="detail?.amount || 0"
      :gap="detail?.gap || 0"
      :hard-block-enabled="Boolean(detail?.hardBlockEnabled)"
      @remediate="remediate"
      @continue-submit="doSubmit"
    />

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
import InsufficientBalanceDialog from '../components/InsufficientBalanceDialog.vue'
import { getExpense, submitExpense, voidExpense } from '../api/expenses'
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
const dialogVisible = ref(false)

const ownOrAdmin = computed(() => {
  if (!detail.value) {
    return false
  }
  return userStore.roleCode === 'ADMIN' ||
    (userStore.roleCode === 'APPLICANT' && detail.value.applicant === userStore.user?.username)
})

const showInsufficientAlert = computed(() => {
  if (!detail.value) {
    return false
  }
  return Boolean(detail.value.insufficientFlag) || Number(detail.value.gap || 0) > 0
})

const dialogAvailable = computed(() => {
  if (!detail.value) {
    return 0
  }
  return detail.value.balance?.available ?? detail.value.availableExcludingSelf ?? 0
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

async function submitFromDetail() {
  if (Number(detail.value?.gap || 0) > 0) {
    dialogVisible.value = true
    return
  }
  await doSubmit()
}

async function doSubmit() {
  acting.value = true
  try {
    const { data } = await submitExpense(requestId.value)
    detail.value = data
    if (data.insufficientFlag) {
      ElMessage({ message: '已提交并标记：余额不足-待补救', type: 'warning', duration: 4000 })
    } else {
      ElMessage({ message: '已提交', type: 'success', duration: 2000 })
    }
  } catch (error) {
    await loadDetail()
  } finally {
    acting.value = false
  }
}

async function voidRequest() {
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
  acting.value = true
  try {
    const { data } = await voidExpense(requestId.value, remark)
    detail.value = data
    ElMessage({ message: '已作废', type: 'success', duration: 2000 })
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
  gap: 12px;
  margin-top: 20px;
}
</style>
