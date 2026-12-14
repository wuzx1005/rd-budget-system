<template>
  <div class="page">
    <div class="card">
      <div class="toolbar">
        <span class="text-muted">科目编码与大类随 Flyway 种子维护，页面仅支持启用/停用。</span>
      </div>
      <el-table v-loading="loading" :data="subjects" border>
        <el-table-column prop="subjectCode" label="科目编码" width="160" />
        <el-table-column prop="subjectName" label="科目名称" min-width="140" />
        <el-table-column prop="category" label="大类" width="140" />
        <el-table-column prop="ownerDept" label="归口部门" width="160" />
        <el-table-column label="预算可控" width="110">
          <template #default="{ row }">{{ row.budgetControllable ? '是' : '否' }}</template>
        </el-table-column>
        <el-table-column label="状态" width="130">
          <template #default="{ row }">
            <el-switch
              v-model="row.enabled"
              :disabled="!isAdmin"
              active-text="启用"
              inactive-text="停用"
              inline-prompt
              @change="toggle(row)"
            />
          </template>
        </el-table-column>
      </el-table>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { listSubjects, setSubjectEnabled } from '../api/subjects'
import { useUserStore } from '../stores/user'

const userStore = useUserStore()
const subjects = ref([])
const loading = ref(false)
const isAdmin = computed(() => userStore.roleCode === 'ADMIN')

async function load() {
  loading.value = true
  try {
    const { data } = await listSubjects()
    subjects.value = data
  } finally {
    loading.value = false
  }
}

async function toggle(row) {
  try {
    await setSubjectEnabled(row.subjectCode, row.enabled)
    ElMessage({ message: '状态已更新', type: 'success', duration: 2000 })
  } catch (error) {
    row.enabled = !row.enabled
  }
}

onMounted(load)
</script>
