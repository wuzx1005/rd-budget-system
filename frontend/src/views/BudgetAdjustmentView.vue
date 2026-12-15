<template>
  <div class="page">
    <div class="card">
      <div class="toolbar">
        <span class="toolbar-label">项目</span>
        <el-select v-model="projectId" placeholder="请选择项目" style="width: 320px" @change="onProjectChange">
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
        <span v-if="baseline" class="text-muted">
          有效版本 {{ baseline.versionLabel }} · 调剂上限比例 {{ percent(baseline.capRatio) }}
        </span>
        <span v-else-if="projectId" class="text-muted">该项目暂无已批准预算，无法发起调整</span>
      </div>

      <el-tabs v-model="formType">
        <el-tab-pane label="基线修正" name="基线修正">
          <el-form label-width="110px" class="adjust-form">
            <el-form-item label="科目" required>
              <el-select v-model="form.subjectCode" placeholder="请选择科目" style="width: 260px">
                <el-option
                  v-for="item in subjectItems"
                  :key="item.subjectCode"
                  :label="`${item.subjectCode} ${item.subjectName}`"
                  :value="item.subjectCode"
                />
              </el-select>
            </el-form-item>
            <el-form-item label="当前调整后预算">
              <span class="amount">¥{{ formatAmount(currentItem?.adjustedBudget) }}</span>
            </el-form-item>
            <el-form-item label="变动额" required>
              <el-input-number v-model="form.delta" :precision="2" :controls="false" style="width: 200px" />
              <span class="text-muted hint">可正可负，0 不生效</span>
            </el-form-item>
            <el-form-item label="调整后预览">
              <span class="amount preview" :class="{ negative: previewAfter < 0 }">¥{{ formatAmount(previewAfter) }}</span>
            </el-form-item>
          </el-form>
        </el-tab-pane>

        <el-tab-pane label="科目调剂" name="科目调剂">
          <el-form label-width="110px" class="adjust-form">
            <el-form-item label="转出科目" required>
              <el-select v-model="form.fromSubjectCode" placeholder="请选择转出科目" style="width: 260px">
                <el-option
                  v-for="item in subjectItems"
                  :key="item.subjectCode"
                  :label="`${item.subjectCode} ${item.subjectName}`"
                  :value="item.subjectCode"
                />
              </el-select>
            </el-form-item>
            <el-form-item label="转入科目" required>
              <el-select v-model="form.toSubjectCode" placeholder="请选择转入科目" style="width: 260px">
                <el-option
                  v-for="item in subjectItems"
                  :key="item.subjectCode"
                  :label="`${item.subjectCode} ${item.subjectName}`"
                  :value="item.subjectCode"
                />
              </el-select>
            </el-form-item>
            <el-form-item label="调剂金额" required>
              <el-input-number v-model="form.amount" :min="0" :precision="2" :controls="false" style="width: 200px" />
            </el-form-item>
            <el-form-item label="实时校验">
              <div class="transfer-check">
                <span>转出后 ¥{{ formatAmount(transferPreview.fromAfter) }}</span>
                <span>转入后 ¥{{ formatAmount(transferPreview.toAfter) }}</span>
                <span>守恒 Σdelta {{ formatAmount(0) }} ✓</span>
                <span>上限 ¥{{ formatAmount(transferPreview.cap) }}</span>
                <el-tag v-if="transferValid" type="success">校验通过</el-tag>
                <el-tag v-else type="danger">{{ transferMessage }}</el-tag>
              </div>
            </el-form-item>
          </el-form>
        </el-tab-pane>

        <el-tab-pane label="预算变更" name="预算变更">
          <el-form label-width="110px" class="adjust-form">
            <el-form-item label="科目" required>
              <el-select v-model="form.subjectCode" placeholder="请选择科目" style="width: 260px">
                <el-option
                  v-for="item in subjectItems"
                  :key="item.subjectCode"
                  :label="`${item.subjectCode} ${item.subjectName}`"
                  :value="item.subjectCode"
                />
              </el-select>
            </el-form-item>
            <el-form-item label="当前调整后预算">
              <span class="amount">¥{{ formatAmount(currentItem?.adjustedBudget) }}</span>
            </el-form-item>
            <el-form-item label="变动额" required>
              <el-input-number v-model="form.delta" :precision="2" :controls="false" style="width: 200px" />
              <span class="text-muted hint">可正可负，0 不生效</span>
            </el-form-item>
            <el-form-item label="依据单据" required>
              <el-input v-model="form.evidenceDoc" placeholder="客户变更单编号 / 文件名" style="width: 320px" maxlength="255" />
            </el-form-item>
            <el-form-item label="调整后预览">
              <span class="amount preview" :class="{ negative: previewAfter < 0 }">¥{{ formatAmount(previewAfter) }}</span>
            </el-form-item>
          </el-form>
        </el-tab-pane>
      </el-tabs>

      <el-form label-width="110px" class="reason-form">
        <el-form-item label="调整原因" required>
          <el-input
            v-model="form.reason"
            type="textarea"
            :rows="2"
            maxlength="500"
            show-word-limit
            placeholder="说明调整原因"
          />
        </el-form-item>
      </el-form>

      <div class="actions">
        <el-button :loading="saving" @click="save(false)">保存草稿</el-button>
        <el-button type="primary" :loading="saving" @click="save(true)">提交申请</el-button>
      </div>
    </div>

    <div class="card">
      <div class="card-title">我的调整记录</div>
      <el-table v-loading="loadingRecords" :data="records" border>
        <el-table-column label="项目" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">{{ row.projectId }} {{ row.projectName }}</template>
        </el-table-column>
        <el-table-column prop="adjustType" label="类型" width="130" />
        <el-table-column label="科目" width="150">
          <template #default="{ row }">{{ row.subjectCode }} {{ row.subjectName }}</template>
        </el-table-column>
        <el-table-column label="前金额" width="130" align="right">
          <template #default="{ row }">¥{{ formatAmount(row.beforeAmount) }}</template>
        </el-table-column>
        <el-table-column label="变动" width="130" align="right">
          <template #default="{ row }">
            <span :class="{ negative: Number(row.delta) < 0 }">{{ signed(row.delta) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="后金额" width="130" align="right">
          <template #default="{ row }">¥{{ formatAmount(row.afterAmount) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="adjustmentStatusType(row.status)">{{ row.status }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="发起时间" width="170">
          <template #default="{ row }">{{ formatDateTime(row.operatedAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="110" fixed="right">
          <template #default="{ row }">
            <el-button v-if="row.status === '草稿'" link type="primary" @click="submitDraft(row)">提交</el-button>
            <span v-else class="text-muted">—</span>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无调整记录" />
        </template>
      </el-table>
      <div class="pagination">
        <el-pagination
          v-model:current-page="page"
          v-model:page-size="size"
          :page-sizes="[10, 20, 50]"
          :total="total"
          layout="total, sizes, prev, pager, next"
          @current-change="loadRecords"
          @size-change="onSizeChange"
        />
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { listProjects } from '../api/projects'
import {
  createAdjustment,
  getAdjustmentBaseline,
  listAdjustments,
  submitAdjustment
} from '../api/adjustments'
import { useUserStore } from '../stores/user'
import { adjustmentStatusType, formatAmount, formatDateTime } from '../utils/format'

const STATUS_ORDER = ['未立项', '立项中', '立项完成', '开发中', '已结项']
const ADJUST_TYPES = ['基线修正', '科目调剂', '预算变更']
const route = useRoute()
const userStore = useUserStore()

const projects = ref([])
const projectId = ref('')
const baseline = ref(null)
const formType = ref('基线修正')
const form = reactive({
  subjectCode: '',
  delta: 0,
  fromSubjectCode: '',
  toSubjectCode: '',
  amount: 0,
  evidenceDoc: '',
  reason: ''
})
const saving = ref(false)

const records = ref([])
const total = ref(0)
const page = ref(1)
const size = ref(10)
const loadingRecords = ref(false)

const subjectItems = computed(() => baseline.value?.items || [])

const currentItem = computed(() => {
  if (formType.value === '科目调剂') {
    return null
  }
  return subjectItems.value.find((item) => item.subjectCode === form.subjectCode) || null
})

const fromItem = computed(
  () => subjectItems.value.find((item) => item.subjectCode === form.fromSubjectCode) || null
)
const toItem = computed(
  () => subjectItems.value.find((item) => item.subjectCode === form.toSubjectCode) || null
)

const previewAfter = computed(() => {
  const base = Number(currentItem.value?.adjustedBudget || 0)
  return base + Number(form.delta || 0)
})

const transferPreview = computed(() => {
  const fromBase = Number(fromItem.value?.adjustedBudget || 0)
  const toBase = Number(toItem.value?.adjustedBudget || 0)
  const amount = Number(form.amount || 0)
  return {
    fromAfter: fromBase - amount,
    toAfter: toBase + amount,
    cap: Number(fromItem.value?.transferCap || 0)
  }
})

const transferValid = computed(() => {
  if (!fromItem.value || !toItem.value) {
    return false
  }
  if (form.fromSubjectCode === form.toSubjectCode) {
    return false
  }
  if (!(Number(form.amount) > 0)) {
    return false
  }
  return Number(form.amount) <= transferPreview.value.cap
})

const transferMessage = computed(() => {
  if (!fromItem.value || !toItem.value) {
    return '请选择转出与转入科目'
  }
  if (form.fromSubjectCode === form.toSubjectCode) {
    return '转出与转入科目不能相同'
  }
  if (!(Number(form.amount) > 0)) {
    return '调剂金额必须大于 0'
  }
  return `超出调剂上限 ¥${formatAmount(transferPreview.value.cap)}`
})

function eligible(status) {
  return STATUS_ORDER.indexOf(status) >= STATUS_ORDER.indexOf('立项完成')
}

function percent(ratio) {
  return `${Math.round(Number(ratio || 0) * 100)}%`
}

function signed(value) {
  const number = Number(value || 0)
  const prefix = number > 0 ? '+' : ''
  return `${prefix}¥${formatAmount(number)}`
}

async function loadProjects() {
  const { data } = await listProjects({ page: 1, size: 100 })
  projects.value = data.items
  const queryProjectId = typeof route.query.projectId === 'string' ? route.query.projectId : ''
  if (queryProjectId) {
    const target = data.items.find((item) => item.projectId === queryProjectId && eligible(item.status))
    if (target) {
      projectId.value = target.projectId
      await loadBaseline()
      await applyQueryPrefill()
    } else {
      ElMessage({ message: '预填项目不存在或不满足调整条件，请手动选择', type: 'warning', duration: 3000 })
    }
    return
  }
  const preferred = data.items.find((item) => item.projectId === 'R27001' && eligible(item.status))
  if (preferred) {
    projectId.value = preferred.projectId
    await loadBaseline()
  }
}

async function applyQueryPrefill() {
  const queryTab = typeof route.query.tab === 'string' ? route.query.tab : ''
  if (queryTab && ADJUST_TYPES.includes(queryTab)) {
    formType.value = queryTab
  }
  if (!baseline.value) {
    return
  }
  const nextFormType = formType.value
  if (nextFormType === '科目调剂') {
    const toCode = typeof route.query.toSubjectCode === 'string' ? route.query.toSubjectCode : ''
    if (toCode) {
      if (subjectItems.value.some((item) => item.subjectCode === toCode)) {
        form.toSubjectCode = toCode
      } else {
        ElMessage({ message: `科目 ${toCode} 不在当前项目有效预算中，未预填`, type: 'warning', duration: 3000 })
      }
    }
    return
  }
  const subjectCode = typeof route.query.subjectCode === 'string' ? route.query.subjectCode : ''
  if (subjectCode) {
    if (subjectItems.value.some((item) => item.subjectCode === subjectCode)) {
      form.subjectCode = subjectCode
    } else {
      ElMessage({ message: `科目 ${subjectCode} 不在当前项目有效预算中，未预填`, type: 'warning', duration: 3000 })
    }
  }
}

async function onProjectChange() {
  clearForm()
  await loadBaseline()
  await loadRecords()
}

async function loadBaseline() {
  baseline.value = null
  if (!projectId.value) {
    return
  }
  try {
    const { data } = await getAdjustmentBaseline(projectId.value)
    baseline.value = data
  } catch (error) {
    baseline.value = null
  }
}

function clearForm() {
  form.subjectCode = ''
  form.delta = 0
  form.fromSubjectCode = ''
  form.toSubjectCode = ''
  form.amount = 0
  form.evidenceDoc = ''
  form.reason = ''
}

function validate() {
  if (!projectId.value) {
    return '请选择项目'
  }
  if (!baseline.value) {
    return '该项目没有有效预算，无法调整'
  }
  if (!form.reason.trim()) {
    return '调整原因不能为空'
  }
  if (formType.value === '科目调剂') {
    if (!form.fromSubjectCode || !form.toSubjectCode) {
      return '请选择转出与转入科目'
    }
    if (form.fromSubjectCode === form.toSubjectCode) {
      return '转出与转入科目不能相同'
    }
    if (!(Number(form.amount) > 0)) {
      return '调剂金额必须大于 0'
    }
    if (!transferValid.value) {
      return transferMessage.value
    }
    return null
  }
  if (!form.subjectCode) {
    return '请选择科目'
  }
  if (!form.delta || Number(form.delta) === 0) {
    return '变动额不能为 0'
  }
  if (previewAfter.value < 0) {
    return '调整后金额不能为负'
  }
  if (formType.value === '预算变更' && !form.evidenceDoc.trim()) {
    return '预算变更必须填写依据单据'
  }
  return null
}

function payload() {
  const common = {
    projectId: projectId.value,
    adjustType: formType.value,
    reason: form.reason.trim()
  }
  if (formType.value === '科目调剂') {
    return {
      ...common,
      fromSubjectCode: form.fromSubjectCode,
      toSubjectCode: form.toSubjectCode,
      amount: Number(form.amount)
    }
  }
  return {
    ...common,
    subjectCode: form.subjectCode,
    delta: Number(form.delta),
    evidenceDoc: formType.value === '预算变更' ? form.evidenceDoc.trim() : null
  }
}

async function save(submitAfter) {
  const error = validate()
  if (error) {
    ElMessage({ message: error, type: 'warning', duration: 3000 })
    return
  }
  saving.value = true
  try {
    const { data } = await createAdjustment(payload())
    if (submitAfter) {
      await submitAdjustment(data.records[0].adjustId)
      ElMessage({ message: '已提交审批', type: 'success', duration: 2000 })
    } else {
      ElMessage({ message: '草稿已保存', type: 'success', duration: 2000 })
    }
    clearForm()
    await Promise.all([loadBaseline(), loadRecords()])
  } finally {
    saving.value = false
  }
}

async function submitDraft(row) {
  try {
    await ElMessageBox.confirm('确认提交该调整进入审批？', '提交审批', {
      confirmButtonText: '提交',
      cancelButtonText: '取消'
    })
  } catch (error) {
    return
  }
  await submitAdjustment(row.adjustId)
  ElMessage({ message: '已提交审批', type: 'success', duration: 2000 })
  await loadRecords()
}

async function loadRecords() {
  loadingRecords.value = true
  try {
    const { data } = await listAdjustments({
      operator: userStore.user?.username,
      page: page.value,
      size: size.value
    })
    records.value = data.items
    total.value = data.total
  } finally {
    loadingRecords.value = false
  }
}

function onSizeChange() {
  page.value = 1
  loadRecords()
}

onMounted(async () => {
  await loadProjects()
  await loadRecords()
})
</script>

<style scoped>
.option-status {
  float: right;
  color: #909399;
  font-size: 12px;
}

.adjust-form {
  max-width: 760px;
  margin-top: 8px;
}

.reason-form {
  max-width: 760px;
}

.hint {
  margin-left: 12px;
}

.preview {
  font-size: 16px;
  font-weight: 600;
}

.transfer-check {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 16px;
}

.actions {
  display: flex;
  justify-content: flex-end;
  gap: 12px;
  margin-top: 16px;
}

.pagination {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}
</style>
