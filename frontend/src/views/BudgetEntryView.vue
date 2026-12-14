<template>
  <div class="page">
    <div class="card">
      <div class="toolbar entry-toolbar">
        <span class="toolbar-label">项目</span>
        <el-select
          v-model="projectId"
          placeholder="请选择项目"
          style="width: 300px"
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

        <span class="toolbar-label">版本</span>
        <el-select
          v-model="versionId"
          placeholder="请选择版本"
          style="width: 220px"
          :disabled="!projectId"
          @change="loadVersion"
        >
          <el-option
            v-for="item in versions"
            :key="item.id"
            :label="`${item.versionLabel}（${item.status}）`"
            :value="item.id"
          />
        </el-select>
        <el-button :disabled="!projectId" @click="createNewVersion">新建版本</el-button>

        <span class="toolbar-label">月份</span>
        <el-date-picker
          v-model="month"
          type="month"
          value-format="YYYY-MM"
          placeholder="选择月份"
          style="width: 150px"
        />

        <span class="toolbar-label">承担方</span>
        <el-select v-model="bearParty" style="width: 140px">
          <el-option v-for="item in bearParties" :key="item" :label="item" :value="item" />
        </el-select>
      </div>

      <el-alert
        v-if="selectedProject && !eligible(selectedProject.status)"
        type="warning"
        :closable="false"
        show-icon
        title="项目未立项，不能录入预算"
        class="entry-alert"
      />

      <div v-if="versionDetail" class="status-line">
        <span>当前版本：{{ versionDetail.versionLabel }}</span>
        <el-tag :type="budgetStatusType(versionDetail.status)">{{ versionDetail.status }}</el-tag>
        <span v-if="versionDetail.status !== '草稿'" class="text-muted">该版本不可编辑</span>
      </div>

      <div v-if="!versionDetail" class="empty-block">
        <el-empty :description="projectId ? '暂无预算版本，请新建版本' : '请选择项目'">
          <el-button v-if="projectId" type="primary" @click="createNewVersion">新建版本</el-button>
        </el-empty>
      </div>

      <template v-else>
        <el-table v-loading="loading" :data="rows" border class="grid">
          <el-table-column prop="subjectName" label="科目" width="130" fixed />
          <el-table-column label="参考数量" width="160">
            <template #default="{ row }">
              <span class="text-muted">{{ referenceText(row.subjectCode) }}</span>
            </template>
          </el-table-column>
          <el-table-column v-for="phase in phases" :key="phase" :label="phase" min-width="140" align="right">
            <template #default="{ row }">
              <el-input-number
                v-model="grid[cellKey(row.subjectCode, phase)]"
                :min="0"
                :precision="2"
                :controls="false"
                :disabled="!editable"
                placeholder=""
                style="width: 100%"
              />
            </template>
          </el-table-column>
          <el-table-column label="行合计" width="150" align="right">
            <template #default="{ row }">¥{{ formatAmount(rowTotal(row.subjectCode)) }}</template>
          </el-table-column>
        </el-table>

        <div class="entry-footer">
          <div class="grand-total">
            合计：<strong>¥{{ formatAmount(grandTotal) }}</strong>
          </div>
          <div v-if="editable" class="footer-actions">
            <el-button :loading="saving" @click="save">保存</el-button>
            <el-button type="primary" :loading="submitting" @click="submit">提交会审</el-button>
          </div>
        </div>
      </template>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { listProjects } from '../api/projects'
import { listSubjects } from '../api/subjects'
import {
  createVersion,
  getVersion,
  listVersions,
  saveLines,
  submitVersion
} from '../api/budgets'
import { budgetStatusType, formatAmount } from '../utils/format'

const PHASES = ['KO-TR4', 'TR4-T0', 'T0-TR5', 'TR5-维护']
const BEAR_PARTIES = ['公司承担', '客户承担']
const ELIGIBLE_STATUSES = ['立项完成', '开发中', '已结项']
const REFERENCE_QUANTITY = {
  SAMPLE: '27/235/276/247 台',
  TOOL_PROTO: '26/38/22 台'
}

const phases = PHASES
const bearParties = BEAR_PARTIES
const projects = ref([])
const subjects = ref([])
const versions = ref([])
const versionDetail = ref(null)
const projectId = ref('')
const versionId = ref(null)
const month = ref(currentMonth())
const bearParty = ref('公司承担')
const grid = reactive({})
const loading = ref(false)
const saving = ref(false)
const submitting = ref(false)

const selectedProject = computed(() => projects.value.find((item) => item.projectId === projectId.value) || null)
const rows = computed(() => subjects.value.filter((item) => item.enabled))
const editable = computed(() => versionDetail.value?.status === '草稿')
const grandTotal = computed(() =>
  rows.value.reduce((sum, subject) => sum + rowTotal(subject.subjectCode), 0)
)

function currentMonth() {
  const now = new Date()
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}`
}

function eligible(status) {
  return ELIGIBLE_STATUSES.includes(status)
}

function cellKey(subjectCode, phase) {
  return `${subjectCode}|${phase}`
}

function referenceText(subjectCode) {
  return REFERENCE_QUANTITY[subjectCode] || '—'
}

function rowTotal(subjectCode) {
  return PHASES.reduce((sum, phase) => {
    const value = grid[cellKey(subjectCode, phase)]
    return sum + (value === null || value === undefined ? 0 : Number(value))
  }, 0)
}

function rebuildGrid() {
  Object.keys(grid).forEach((key) => delete grid[key])
  const stored = {}
  if (versionDetail.value?.lines) {
    versionDetail.value.lines.forEach((line) => {
      if (line.month === month.value && line.bearParty === bearParty.value) {
        stored[cellKey(line.subjectCode, line.phase)] = Number(line.amount)
      }
    })
  }
  rows.value.forEach((subject) => {
    PHASES.forEach((phase) => {
      const key = cellKey(subject.subjectCode, phase)
      grid[key] = Object.prototype.hasOwnProperty.call(stored, key) ? stored[key] : null
    })
  })
}

async function loadProjects() {
  const { data } = await listProjects({ page: 1, size: 100 })
  projects.value = data.items
}

async function loadSubjects() {
  const { data } = await listSubjects({ enabled: true })
  subjects.value = data
  rebuildGrid()
}

async function onProjectChange() {
  versionId.value = null
  versionDetail.value = null
  versions.value = []
  await loadVersions()
}

async function loadVersions() {
  if (!projectId.value) {
    return
  }
  const { data } = await listVersions(projectId.value)
  versions.value = data.items || []
  if (versions.value.length === 0) {
    versionId.value = null
    versionDetail.value = null
    return
  }
  const preferred = versions.value.find((item) => item.status === '草稿')
    || versions.value.find((item) => item.status === '会审中')
    || versions.value[0]
  versionId.value = preferred.id
  await loadVersion()
}

async function loadVersion() {
  if (!versionId.value) {
    versionDetail.value = null
    return
  }
  loading.value = true
  try {
    const { data } = await getVersion(versionId.value)
    versionDetail.value = data
    rebuildGrid()
  } finally {
    loading.value = false
  }
}

async function createNewVersion() {
  if (!projectId.value) {
    return
  }
  try {
    const { data } = await createVersion(projectId.value)
    ElMessage({ message: '已创建新版本', type: 'success', duration: 2000 })
    await loadVersions()
    versionId.value = data.id
    await loadVersion()
  } catch (error) {
    // 错误提示由拦截器统一展示
  }
}

async function save() {
  if (!versionDetail.value) {
    return
  }
  if (!month.value) {
    ElMessage({ message: '请选择月份', type: 'warning', duration: 2000 })
    return
  }
  const entries = []
  rows.value.forEach((subject) => {
    PHASES.forEach((phase) => {
      const value = grid[cellKey(subject.subjectCode, phase)]
      if (value !== null && value !== undefined && value !== '') {
        entries.push({ subjectCode: subject.subjectCode, phase, amount: value })
      }
    })
  })
  saving.value = true
  try {
    const { data } = await saveLines(versionDetail.value.id, {
      month: month.value,
      bearParty: bearParty.value,
      entries
    })
    versionDetail.value = data
    rebuildGrid()
    ElMessage({ message: '保存成功', type: 'success', duration: 2000 })
  } finally {
    saving.value = false
  }
}

async function submit() {
  if (!versionDetail.value) {
    return
  }
  try {
    await ElMessageBox.confirm('提交后版本不可编辑，确认提交会审？', '提交会审', {
      type: 'warning',
      confirmButtonText: '确定',
      cancelButtonText: '取消'
    })
  } catch (error) {
    return
  }
  submitting.value = true
  try {
    const { data } = await submitVersion(versionDetail.value.id)
    versionDetail.value = data
    rebuildGrid()
    await loadVersions()
    ElMessage({ message: '已提交会审', type: 'success', duration: 2000 })
  } finally {
    submitting.value = false
  }
}

watch([month, bearParty], rebuildGrid)
watch(versionDetail, rebuildGrid)

onMounted(async () => {
  await Promise.all([loadProjects(), loadSubjects()])
})
</script>

<style scoped>
.entry-toolbar {
  flex-wrap: wrap;
}

.toolbar-label {
  color: #606266;
  font-size: 14px;
}

.option-status {
  float: right;
  color: #909399;
  font-size: 12px;
  margin-left: 12px;
}

.entry-alert {
  margin-bottom: 12px;
}

.status-line {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 12px;
}

.empty-block {
  padding: 24px 0;
}

.entry-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 16px;
}

.grand-total {
  font-size: 14px;
}

.grand-total strong {
  font-size: 18px;
  color: #303133;
}

.footer-actions {
  display: flex;
  gap: 12px;
}
</style>
