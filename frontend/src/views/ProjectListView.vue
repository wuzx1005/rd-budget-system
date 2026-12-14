<template>
  <div class="page">
    <div class="card">
      <div class="toolbar">
        <el-input
          v-model="filters.keyword"
          placeholder="项目编号/名称"
          clearable
          style="width: 220px"
          @keyup.enter="search"
        />
        <el-select v-model="filters.status" placeholder="全部状态" clearable style="width: 160px">
          <el-option v-for="status in statusOptions" :key="status" :label="status" :value="status" />
        </el-select>
        <el-button type="primary" @click="search">查询</el-button>
        <el-button @click="reset">重置</el-button>
        <div v-if="canWrite" class="toolbar-right">
          <el-button type="primary" @click="router.push('/projects/new')">新建项目</el-button>
        </div>
      </div>

      <el-table v-loading="loading" :data="rows" border>
        <el-table-column prop="projectId" label="项目编号" width="120" />
        <el-table-column prop="projectName" label="项目名称" min-width="200" show-overflow-tooltip />
        <el-table-column prop="platform" label="平台" width="110" />
        <el-table-column prop="projectLevel" label="等级" width="130" />
        <el-table-column prop="customer" label="客户" width="120" />
        <el-table-column label="状态" width="110">
          <template #default="{ row }">
            <el-tag :type="projectStatusType(row.status)">{{ row.status }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="立项日期" width="120">
          <template #default="{ row }">{{ row.charterDate || '—' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="220" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="router.push(`/projects/${row.projectId}`)">详情</el-button>
            <el-button
              v-if="canWrite"
              link
              type="primary"
              @click="router.push(`/projects/${row.projectId}/edit`)"
            >
              编辑
            </el-button>
            <el-button v-if="canDelete" link type="danger" @click="remove(row)">删除</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无项目">
            <el-button v-if="canWrite" type="primary" @click="router.push('/projects/new')">新建项目</el-button>
          </el-empty>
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
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { deleteProject, listProjects } from '../api/projects'
import { useUserStore } from '../stores/user'
import { projectStatusType } from '../utils/format'

const router = useRouter()
const userStore = useUserStore()

const statusOptions = ['未立项', '立项中', '立项完成', '开发中', '已结项']
const filters = reactive({ keyword: '', status: '' })
const rows = ref([])
const total = ref(0)
const page = ref(1)
const size = ref(10)
const loading = ref(false)

const canWrite = computed(() => ['ADMIN', 'PMO'].includes(userStore.roleCode))
const canDelete = computed(() => userStore.roleCode === 'ADMIN')

async function load() {
  loading.value = true
  try {
    const params = { page: page.value, size: size.value }
    if (filters.keyword.trim()) {
      params.keyword = filters.keyword.trim()
    }
    if (filters.status) {
      params.status = filters.status
    }
    const { data } = await listProjects(params)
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
  filters.keyword = ''
  filters.status = ''
  page.value = 1
  load()
}

function onSizeChange() {
  page.value = 1
  load()
}

async function remove(row) {
  try {
    await ElMessageBox.confirm(`确定删除项目「${row.projectName}」吗？`, '删除确认', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消'
    })
  } catch (error) {
    return
  }
  await deleteProject(row.projectId)
  ElMessage({ message: '删除成功', type: 'success', duration: 2000 })
  load()
}

onMounted(load)
</script>

<style scoped>
.pagination {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}
</style>
