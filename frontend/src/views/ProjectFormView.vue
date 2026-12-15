<template>
  <div class="page">
    <div class="card">
      <div class="card-title">{{ isEdit ? '编辑项目' : '新建项目' }}</div>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="120px">
        <el-row :gutter="24">
          <el-col :span="12">
            <el-form-item label="项目编号" prop="projectId">
              <el-input v-model="form.projectId" :disabled="isEdit" placeholder="如 R27001" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="项目名称" prop="projectName">
              <el-input v-model="form.projectName" placeholder="请输入项目名称" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="平台">
              <el-input v-model="form.platform" placeholder="请输入平台" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="项目等级">
              <el-select v-model="form.projectLevel" placeholder="请选择项目等级" style="width: 100%">
                <el-option v-for="level in levelOptions" :key="level" :label="level" :value="level" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="客户">
              <el-input v-model="form.customer" placeholder="请输入客户" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="客户等级">
              <el-select v-model="form.customerGrade" placeholder="请选择客户等级" style="width: 100%">
                <el-option v-for="grade in gradeOptions" :key="grade" :label="grade" :value="grade" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="立项日期">
              <el-date-picker
                v-model="form.charterDate"
                type="date"
                value-format="YYYY-MM-DD"
                placeholder="选择立项日期"
                style="width: 100%"
              />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="当前节点">
              <el-select v-model="form.currentNode" placeholder="请选择当前节点" style="width: 100%">
                <el-option v-for="node in nodeOptions" :key="node" :label="node" :value="node" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="TR4 日期">
              <el-date-picker
                v-model="form.tr4Date"
                type="date"
                value-format="YYYY-MM-DD"
                placeholder="选择 TR4 日期"
                style="width: 100%"
              />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="T0 日期">
              <el-date-picker
                v-model="form.t0Date"
                type="date"
                value-format="YYYY-MM-DD"
                placeholder="选择 T0 日期"
                style="width: 100%"
              />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="TR5 日期">
              <el-date-picker
                v-model="form.tr5Date"
                type="date"
                value-format="YYYY-MM-DD"
                placeholder="选择 TR5 日期"
                style="width: 100%"
              />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="EWP 日期">
              <el-date-picker
                v-model="form.ewpDate"
                type="date"
                value-format="YYYY-MM-DD"
                placeholder="选择 EWP 日期"
                style="width: 100%"
              />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="项目状态" prop="status">
              <el-select
                v-if="!statusLocked"
                v-model="form.status"
                placeholder="请选择项目状态"
                style="width: 100%"
              >
                <el-option v-for="status in statusOptions" :key="status" :label="status" :value="status" />
              </el-select>
              <div v-else class="status-locked">
                <el-tag :type="projectStatusType(form.status)">{{ form.status }}</el-tag>
                <span class="text-muted status-locked-tip">项目处于结算状态，请到 EWP 结算页重开结算后修改</span>
              </div>
            </el-form-item>
          </el-col>
        </el-row>
        <div class="form-actions">
          <el-button @click="cancel">取消</el-button>
          <el-button type="primary" :loading="saving" @click="save">保存</el-button>
        </div>
      </el-form>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { createProject, getProject, updateProject } from '../api/projects'
import { projectStatusType } from '../utils/format'

const route = useRoute()
const router = useRouter()
const formRef = ref(null)
const saving = ref(false)
const isEdit = computed(() => Boolean(route.params.projectId))

const statusOptions = ['未立项', '立项中', '立项完成', '开发中', '进行中', '已结项']
const STATUS_LOCKED = ['待结算', '已结算']
const levelOptions = ['新平台', '高难度定制', '中等难度定制', '低难度定制', '纯衍生']
const gradeOptions = ['S', 'A', 'B', 'C', 'D']
const NODE_OPTIONS = ['Charter', 'TR3', 'TR4', 'TR4a', 'TR5', 'TR6', 'EWP']

const form = reactive({
  projectId: '',
  projectName: '',
  platform: '',
  projectLevel: '',
  customer: '',
  customerGrade: '',
  charterDate: null,
  tr4Date: null,
  t0Date: null,
  tr5Date: null,
  ewpDate: null,
  currentNode: '',
  status: '立项完成'
})

const nodeOptions = computed(() => (form.status === '未立项' ? ['未立项'] : NODE_OPTIONS))
const statusLocked = computed(() => STATUS_LOCKED.includes(form.status))

watch(() => form.status, (status) => {
  if (status === '未立项') {
    form.currentNode = '未立项'
  } else if (form.currentNode === '未立项') {
    form.currentNode = ''
  }
})

const rules = {
  projectId: [{ required: true, message: '请输入项目编号', trigger: 'blur' }],
  projectName: [{ required: true, message: '请输入项目名称', trigger: 'blur' }],
  status: [{ required: true, message: '请选择项目状态', trigger: 'change' }]
}

onMounted(async () => {
  if (isEdit.value) {
    const { data } = await getProject(route.params.projectId)
    Object.assign(form, data)
    if (!levelOptions.includes(form.projectLevel)) {
      form.projectLevel = ''
    }
    if (!gradeOptions.includes(form.customerGrade)) {
      form.customerGrade = ''
    }
    if (!nodeOptions.value.includes(form.currentNode)) {
      form.currentNode = ''
    }
  }
})

async function save() {
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) {
    return
  }
  saving.value = true
  try {
    const payload = {
      projectId: form.projectId.trim(),
      projectName: form.projectName.trim(),
      platform: form.platform,
      projectLevel: form.projectLevel,
      customer: form.customer,
      customerGrade: form.customerGrade,
      charterDate: form.charterDate,
      tr4Date: form.tr4Date,
      t0Date: form.t0Date,
      tr5Date: form.tr5Date,
      ewpDate: form.ewpDate,
      currentNode: form.currentNode,
      status: form.status
    }
    if (isEdit.value) {
      await updateProject(route.params.projectId, payload)
      ElMessage({ message: '保存成功', type: 'success', duration: 2000 })
      router.push(`/projects/${route.params.projectId}`)
    } else {
      await createProject(payload)
      ElMessage({ message: '创建成功', type: 'success', duration: 2000 })
      router.push('/projects')
    }
  } finally {
    saving.value = false
  }
}

function cancel() {
  router.back()
}
</script>

<style scoped>
.status-locked {
  display: flex;
  align-items: center;
  gap: 10px;
  min-height: 32px;
}

.status-locked-tip {
  line-height: 1.5;
}

.form-actions {
  display: flex;
  justify-content: flex-end;
  gap: 12px;
  margin-top: 8px;
}
</style>
