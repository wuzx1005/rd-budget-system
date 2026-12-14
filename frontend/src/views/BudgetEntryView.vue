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
      <el-alert
        v-else-if="selectedProject && calendarLoaded && phaseGroups.length === 0"
        type="warning"
        :closable="false"
        show-icon
        title="项目缺少阶段日期（立项/TR4/T0/TR5/EWP），暂无可录入的月份，请在项目编辑中补充日期"
        class="entry-alert"
      />

      <div v-if="versionDetail" class="status-line">
        <span>当前版本：{{ versionDetail.versionLabel }}</span>
        <el-tag :type="budgetStatusType(versionDetail.status)">{{ versionDetail.status }}</el-tag>
        <span v-if="versionDetail.status !== '草稿'" class="text-muted">该版本不可编辑</span>
        <span v-if="phaseGroups.length > 0" class="text-muted">按阶段与自然月录入，表格可横向滚动</span>
      </div>

      <div v-if="!versionDetail" class="empty-block">
        <el-empty :description="projectId ? '暂无预算版本，请新建版本' : '请选择项目'">
          <el-button v-if="projectId" type="primary" @click="createNewVersion">新建版本</el-button>
        </el-empty>
      </div>

      <template v-else>
        <el-table
          v-if="phaseGroups.length > 0"
          v-loading="loading"
          :data="rows"
          border
          class="grid"
          show-summary
          :summary-method="summaryMethod"
        >
          <el-table-column prop="subjectName" label="科目" width="130" fixed="left" column-key="subject" />
          <el-table-column label="参考数量" width="160" fixed="left" column-key="ref">
            <template #default="{ row }">
              <span class="text-muted">{{ referenceText(row.subjectCode) }}</span>
            </template>
          </el-table-column>
          <el-table-column
            v-for="group in phaseGroups"
            :key="group.phase"
            :label="group.phase"
            align="center"
          >
            <el-table-column
              v-for="month in group.months"
              :key="`${group.phase}|${month}`"
              :label="month"
              :column-key="`${group.phase}|${month}`"
              min-width="140"
              align="right"
            >
              <template #default="{ row }">
                <el-input-number
                  v-model="grid[cellKey(row.subjectCode, group.phase, month)]"
                  :min="0"
                  :precision="2"
                  :controls="false"
                  :disabled="!editable"
                  placeholder=""
                  style="width: 100%"
                />
              </template>
            </el-table-column>
          </el-table-column>
          <el-table-column label="行合计" width="150" align="right" fixed="right" column-key="rowTotal">
            <template #default="{ row }">¥{{ formatAmount(rowTotal(row.subjectCode)) }}</template>
          </el-table-column>
        </el-table>

        <div v-if="phaseGroups.length > 0" class="entry-footer">
          <div class="grand-total">
            合计：<strong>¥{{ formatAmount(grandTotal) }}</strong>
          </div>
          <div v-if="editable" class="footer-actions">
            <el-button :loading="saving" @click="save">保存</el-button>
            <el-button type="primary" :loading="submitting" @click="submit">提交会审</el-button>
          </div>
        </div>
        <div v-else-if="editable" class="entry-footer">
          <div></div>
          <div class="footer-actions">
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
import { getPhaseMonths, listProjects } from '../api/projects'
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

const bearParties = BEAR_PARTIES
const projects = ref([])
const subjects = ref([])
const versions = ref([])
const versionDetail = ref(null)
const calendar = ref(null)
const calendarLoaded = ref(false)
const projectId = ref('')
const versionId = ref(null)
const bearParty = ref('公司承担')
const grid = reactive({})
const loading = ref(false)
const saving = ref(false)
const submitting = ref(false)

const selectedProject = computed(() => projects.value.find((item) => item.projectId === projectId.value) || null)
const rows = computed(() => subjects.value.filter((item) => item.enabled))
const editable = computed(() => versionDetail.value?.status === '草稿')
const phaseGroups = computed(() => {
  const phases = calendar.value?.phases || []
  return phases.filter((group) => Array.isArray(group.months) && group.months.length > 0)
})
const grandTotal = computed(() =>
  rows.value.reduce((sum, subject) => sum + rowTotal(subject.subjectCode), 0)
)

function eligible(status) {
  return ELIGIBLE_STATUSES.includes(status)
}

function cellKey(subjectCode, phase, month) {
  return `${subjectCode}|${phase}|${month}`
}

function referenceText(subjectCode) {
  return REFERENCE_QUANTITY[subjectCode] || '—'
}

function cellValue(key) {
  const value = grid[key]
  return value === null || value === undefined || value === '' ? 0 : Number(value)
}

function rowTotal(subjectCode) {
  let sum = 0
  phaseGroups.value.forEach((group) => {
    group.months.forEach((month) => {
      sum += cellValue(cellKey(subjectCode, group.phase, month))
    })
  })
  return sum
}

function phaseMonthTotal(columnKey) {
  const separator = columnKey.indexOf('|')
  if (separator < 0) {
    return 0
  }
  const phase = columnKey.slice(0, separator)
  const month = columnKey.slice(separator + 1)
  return rows.value.reduce((sum, subject) => sum + cellValue(cellKey(subject.subjectCode, phase, month)), 0)
}

function summaryMethod({ columns }) {
  return columns.map((column) => {
    const key = column.columnKey
    if (key === 'subject') {
      return '合计'
    }
    if (key === 'ref') {
      return ''
    }
    if (key === 'rowTotal') {
      return `¥${formatAmount(grandTotal.value)}`
    }
    if (key) {
      return formatAmount(phaseMonthTotal(key))
    }
    return ''
  })
}

function rebuildGrid() {
  Object.keys(grid).forEach((key) => delete grid[key])
  const stored = {}
  if (versionDetail.value?.lines) {
    versionDetail.value.lines.forEach((line) => {
      if (line.bearParty === bearParty.value) {
        stored[cellKey(line.subjectCode, line.phase, line.month)] = Number(line.amount)
      }
    })
  }
  rows.value.forEach((subject) => {
    phaseGroups.value.forEach((group) => {
      group.months.forEach((month) => {
        const key = cellKey(subject.subjectCode, group.phase, month)
        grid[key] = Object.prototype.hasOwnProperty.call(stored, key) ? stored[key] : null
      })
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

async function loadCalendar() {
  if (!projectId.value) {
    calendar.value = null
    calendarLoaded.value = false
    rebuildGrid()
    return
  }
  try {
    const { data } = await getPhaseMonths(projectId.value)
    calendar.value = data
  } finally {
    calendarLoaded.value = true
  }
  rebuildGrid()
}

async function onProjectChange() {
  versionId.value = null
  versionDetail.value = null
  versions.value = []
  calendar.value = null
  calendarLoaded.value = false
  await loadCalendar()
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
  if (phaseGroups.value.length === 0) {
    ElMessage({ message: '项目缺少阶段日期，暂无可保存的月份', type: 'warning', duration: 2000 })
    return
  }
  const monthEntries = new Map()
  phaseGroups.value.forEach((group) => {
    group.months.forEach((month) => {
      if (!monthEntries.has(month)) {
        monthEntries.set(month, [])
      }
      rows.value.forEach((subject) => {
        const value = grid[cellKey(subject.subjectCode, group.phase, month)]
        if (value !== null && value !== undefined && value !== '') {
          monthEntries.get(month).push({ subjectCode: subject.subjectCode, phase: group.phase, amount: value })
        }
      })
    })
  })
  saving.value = true
  try {
    for (const [month, entries] of monthEntries.entries()) {
      const hadStored = (versionDetail.value.lines || [])
        .some((line) => line.month === month && line.bearParty === bearParty.value)
      if (entries.length > 0 || hadStored) {
        await saveLines(versionDetail.value.id, {
          month,
          bearParty: bearParty.value,
          entries
        })
      }
    }
    const { data } = await getVersion(versionDetail.value.id)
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

watch([bearParty, calendar], rebuildGrid)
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
  flex-wrap: wrap;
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
