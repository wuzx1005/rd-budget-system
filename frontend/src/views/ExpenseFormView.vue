<template>
  <div class="page">
    <div class="card">
      <div class="toolbar">
        <span class="toolbar-label">项目</span>
        <el-select
          v-model="form.projectId"
          placeholder="请选择项目"
          style="width: 320px"
          @change="onProjectChange"
        >
          <el-option
            v-for="item in projects"
            :key="item.projectId"
            :label="`${item.projectId} ${item.projectName}`"
            :value="item.projectId"
            :disabled="!eligible(item.status)"
          >
            <span>{{ item.projectId }} {{ item.projectName }}</span>
            <span class="option-status">{{ item.status }}</span>
          </el-option>
        </el-select>
        <span class="toolbar-label">科目</span>
        <el-select
          v-model="form.subjectCode"
          placeholder="请选择科目"
          filterable
          style="width: 260px"
          @change="onSubjectChange"
        >
          <el-option
            v-for="item in subjects"
            :key="item.subjectCode"
            :label="`${item.subjectCode} ${item.subjectName}`"
            :value="item.subjectCode"
          />
        </el-select>
        <div v-if="isAdmin" class="toolbar-right hard-block-switch">
          <span class="toolbar-label">余额不足硬拦截</span>
          <el-switch
            :model-value="hardBlockEnabled"
            :loading="switchingHardBlock"
            @change="onHardBlockChange"
          />
        </div>
      </div>

      <BalancePanel
        :balance="balance"
        :loading="balanceLoading"
        :error="balanceError"
        @retry="loadBalance"
        @open-detail="openDrawer"
      />

      <el-form label-width="110px" class="expense-form">
        <el-form-item label="申请金额" required>
          <el-input-number
            v-model="form.amount"
            :min="0"
            :precision="2"
            :controls="false"
            placeholder="0.00"
            style="width: 220px"
          />
        </el-form-item>
        <el-form-item label="申请部门" required>
          <el-input v-model="form.dept" placeholder="请输入申请部门" maxlength="50" style="width: 320px" />
        </el-form-item>
        <el-form-item label="申请备注">
          <el-input
            v-model="form.remark"
            type="textarea"
            :rows="3"
            maxlength="500"
            show-word-limit
            placeholder="选填，最多 500 字"
          />
        </el-form-item>
      </el-form>

      <div class="actions">
        <el-button :loading="saving" @click="saveDraft">保存草稿</el-button>
        <el-button type="primary" :loading="submitting" @click="submitApplication">提交申请</el-button>
        <el-button @click="goBack">取消</el-button>
      </div>
    </div>

    <InsufficientBalanceDialog
      v-model="dialogVisible"
      :subject-name="dialogData.subjectName"
      :subject-code="dialogData.subjectCode"
      :available="dialogData.available"
      :amount="dialogData.amount"
      :gap="dialogData.gap"
      :hard-block-enabled="hardBlockEnabled"
      @remediate="handleRemediate"
      @continue-submit="handleContinueSubmit"
    />

    <BalanceDrilldownDrawer
      v-model="drawerVisible"
      :project-id="form.projectId"
      :subject-code="form.subjectCode"
      :subject-name="selectedSubject?.subjectName || ''"
    />
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import BalancePanel from '../components/BalancePanel.vue'
import BalanceDrilldownDrawer from '../components/BalanceDrilldownDrawer.vue'
import InsufficientBalanceDialog from '../components/InsufficientBalanceDialog.vue'
import { getBalance } from '../api/balances'
import { getBalanceHardBlock, updateBalanceHardBlock } from '../api/configs'
import {
  createExpense,
  getExpense,
  submitExpense,
  updateExpense
} from '../api/expenses'
import { listProjects } from '../api/projects'
import { listSubjects } from '../api/subjects'
import { useUserStore } from '../stores/user'
import { buildRemediationLocation } from '../utils/remediation'

const STATUS_ORDER = ['未立项', '立项中', '立项完成', '开发中', '已结项']
const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const projects = ref([])
const subjects = ref([])
const currentRequestId = ref(route.params.requestId ? Number(route.params.requestId) : null)
const form = reactive({
  projectId: '',
  subjectCode: '',
  amount: null,
  dept: '',
  remark: ''
})

const balance = ref(null)
const balanceLoading = ref(false)
const balanceError = ref('')
let balanceSeq = 0

const saving = ref(false)
const submitting = ref(false)
const hardBlockEnabled = ref(false)
const switchingHardBlock = ref(false)
const drawerVisible = ref(false)
const dialogVisible = ref(false)
const dialogData = reactive({
  subjectName: '',
  subjectCode: '',
  available: 0,
  amount: 0,
  gap: 0
})

const isAdmin = computed(() => userStore.roleCode === 'ADMIN')
const selectedSubject = computed(
  () => subjects.value.find((item) => item.subjectCode === form.subjectCode) || null
)

function eligible(status) {
  return STATUS_ORDER.indexOf(status) >= STATUS_ORDER.indexOf('立项完成')
}

async function loadProjects() {
  const { data } = await listProjects({ page: 1, size: 100 })
  projects.value = data.items
}

async function loadSubjects() {
  const { data } = await listSubjects({ enabled: true })
  subjects.value = data
}

async function loadHardBlock() {
  try {
    const { data } = await getBalanceHardBlock()
    hardBlockEnabled.value = Boolean(data.enabled)
  } catch (error) {
    hardBlockEnabled.value = false
  }
}

async function onHardBlockChange(value) {
  if (switchingHardBlock.value) {
    return
  }
  switchingHardBlock.value = true
  try {
    const { data } = await updateBalanceHardBlock(value)
    hardBlockEnabled.value = Boolean(data.enabled)
    ElMessage({
      message: data.enabled ? '已开启余额不足硬拦截' : '已关闭余额不足硬拦截',
      type: 'success',
      duration: 2000
    })
  } catch (error) {
    hardBlockEnabled.value = !value
  } finally {
    switchingHardBlock.value = false
  }
}

async function loadBalance() {
  const seq = ++balanceSeq
  balanceError.value = ''
  if (!form.projectId || !form.subjectCode) {
    balance.value = null
    balanceLoading.value = false
    return
  }
  balance.value = null
  balanceLoading.value = true
  try {
    const { data } = await getBalance(form.projectId, form.subjectCode)
    if (seq !== balanceSeq) {
      return
    }
    balance.value = data
  } catch (error) {
    if (seq !== balanceSeq) {
      return
    }
    balance.value = null
    balanceError.value = error.response?.data?.message || '余额加载失败'
  } finally {
    if (seq === balanceSeq) {
      balanceLoading.value = false
    }
  }
}

function onProjectChange() {
  loadBalance()
}

function onSubjectChange() {
  const subject = selectedSubject.value
  if (subject?.ownerDept) {
    form.dept = subject.ownerDept
  }
  loadBalance()
}

function openDrawer() {
  if (form.projectId && form.subjectCode) {
    drawerVisible.value = true
  }
}

function validate() {
  if (!form.projectId) {
    return '请选择项目'
  }
  if (!form.subjectCode) {
    return '请选择科目'
  }
  const amount = Number(form.amount)
  if (form.amount === null || form.amount === '' || Number.isNaN(amount) || amount <= 0) {
    return '申请金额必须大于 0'
  }
  if (!form.dept || !form.dept.trim()) {
    return '申请部门不能为空'
  }
  if (form.dept.trim().length > 50) {
    return '申请部门不超过 50 字'
  }
  if (form.remark && form.remark.length > 500) {
    return '申请备注不超过 500 字'
  }
  return null
}

function payload() {
  return {
    projectId: form.projectId,
    subjectCode: form.subjectCode,
    amount: Number(form.amount),
    dept: form.dept.trim(),
    remark: form.remark && form.remark.trim() ? form.remark.trim() : null
  }
}

async function persistDraft() {
  if (currentRequestId.value) {
    await updateExpense(currentRequestId.value, payload())
    return currentRequestId.value
  }
  const { data } = await createExpense(payload())
  currentRequestId.value = data.requestId
  return data.requestId
}

async function saveDraft() {
  const error = validate()
  if (error) {
    ElMessage({ message: error, type: 'warning', duration: 3000 })
    return
  }
  saving.value = true
  try {
    const id = await persistDraft()
    ElMessage({ message: '草稿已保存', type: 'success', duration: 2000 })
    router.push(`/expenses/${id}`)
  } finally {
    saving.value = false
  }
}

async function persistAndSubmit() {
  const id = await persistDraft()
  const { data } = await submitExpense(id)
  if (data.insufficientFlag) {
    ElMessage({ message: '已提交并标记：余额不足-待补救', type: 'warning', duration: 4000 })
  } else {
    ElMessage({ message: '已提交', type: 'success', duration: 2000 })
  }
  router.push(`/expenses/${id}`)
}

async function submitApplication() {
  const error = validate()
  if (error) {
    ElMessage({ message: error, type: 'warning', duration: 3000 })
    return
  }
  submitting.value = true
  try {
    let latest
    try {
      const { data } = await getBalance(form.projectId, form.subjectCode)
      latest = data
      balance.value = data
      balanceError.value = ''
    } catch (err) {
      ElMessage({ message: '余额刷新失败，请稍后重试', type: 'error', duration: 4000 })
      return
    }
    await loadHardBlock()
    const available = Number(latest?.available || 0)
    const amount = Number(form.amount || 0)
    const gap = Math.max(0, Math.round((amount - available) * 100) / 100)
    if (gap > 0) {
      dialogData.subjectName = latest?.subjectName || selectedSubject.value?.subjectName || form.subjectCode
      dialogData.subjectCode = form.subjectCode
      dialogData.available = available
      dialogData.amount = amount
      dialogData.gap = gap
      dialogVisible.value = true
      return
    }
    await persistAndSubmit()
  } catch (err) {
    if (err.response?.status === 409) {
      await Promise.allSettled([loadBalance(), loadHardBlock()])
    }
  } finally {
    submitting.value = false
  }
}

async function handleContinueSubmit() {
  submitting.value = true
  try {
    await persistAndSubmit()
  } catch (err) {
    if (err.response?.status === 409) {
      await Promise.allSettled([loadBalance(), loadHardBlock()])
    }
  } finally {
    submitting.value = false
  }
}

function handleRemediate(type) {
  router.push(buildRemediationLocation(type, form.projectId, form.subjectCode))
}

function goBack() {
  router.push('/expenses')
}

async function init() {
  await Promise.all([loadProjects(), loadSubjects(), loadHardBlock()])
  if (currentRequestId.value) {
    const { data } = await getExpense(currentRequestId.value)
    if (data.status !== '草稿') {
      ElMessage({ message: '仅草稿申请可编辑', type: 'warning', duration: 3000 })
      router.replace(`/expenses/${currentRequestId.value}`)
      return
    }
    form.projectId = data.projectId
    form.subjectCode = data.subjectCode
    form.amount = Number(data.amount)
    form.dept = data.dept
    form.remark = data.remark || ''
    await loadBalance()
    return
  }
  const preferred = projects.value.find((item) => item.projectId === 'R27001' && eligible(item.status))
  if (preferred) {
    form.projectId = preferred.projectId
    await loadBalance()
  }
}

onMounted(init)
</script>

<style scoped>
.option-status {
  float: right;
  color: #909399;
  font-size: 12px;
}

.hard-block-switch {
  display: flex;
  align-items: center;
  gap: 8px;
}

.expense-form {
  max-width: 820px;
  margin-top: 8px;
}

.actions {
  display: flex;
  justify-content: flex-end;
  gap: 12px;
  margin-top: 16px;
}
</style>
