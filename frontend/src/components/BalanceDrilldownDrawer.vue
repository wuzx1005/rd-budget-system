<template>
  <el-drawer
    :model-value="modelValue"
    size="720px"
    :title="drawerTitle"
    @update:model-value="emit('update:modelValue', $event)"
  >
    <div v-loading="loading" class="drawer-body">
      <div v-if="error" class="drawer-error">
        <span>{{ error }}</span>
        <el-button size="small" @click="load">重试</el-button>
      </div>
      <template v-else-if="data">
        <div class="summary-row">
          <div class="summary-item">
            <div class="summary-label">预算额</div>
            <div class="summary-value">¥{{ formatAmount(data.adjustedBudget) }}</div>
          </div>
          <div class="summary-item">
            <div class="summary-label">占用合计</div>
            <div class="summary-value">¥{{ formatAmount(data.occupiedTotal) }}</div>
          </div>
          <div class="summary-item">
            <div class="summary-label">已发生合计</div>
            <div class="summary-value">¥{{ formatAmount(data.incurredTotal) }}</div>
          </div>
          <div class="summary-item">
            <div class="summary-label">可用余额</div>
            <div class="summary-value" :class="{ negative: Number(data.available) < 0 }">
              ¥{{ formatAmount(data.available) }}
            </div>
          </div>
        </div>

        <div class="section-title">占用明细</div>
        <el-table :data="data.occupiedItems || []" border>
          <el-table-column prop="requestId" label="单号" width="90" />
          <el-table-column label="金额" width="140" align="right">
            <template #default="{ row }">¥{{ formatAmount(row.amount) }}</template>
          </el-table-column>
          <el-table-column label="状态" width="140">
            <template #default="{ row }">
              <el-tag :type="expenseStatusType(row.status)">{{ row.status }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="时间" min-width="160">
            <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
          </el-table-column>
          <template #empty>
            <el-empty description="暂无占用明细" />
          </template>
        </el-table>

        <div class="section-title">核销明细</div>
        <el-table :data="data.incurredItems || []" border>
          <el-table-column prop="requestId" label="单号" width="90" />
          <el-table-column label="金额" width="140" align="right">
            <template #default="{ row }">¥{{ formatAmount(row.amount) }}</template>
          </el-table-column>
          <el-table-column label="状态" width="140">
            <template #default="{ row }">
              <el-tag :type="expenseStatusType(row.status)">{{ row.status }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="时间" min-width="160">
            <template #default="{ row }">{{ formatDateTime(row.paidAt) }}</template>
          </el-table-column>
          <template #empty>
            <el-empty description="暂无核销明细" />
          </template>
        </el-table>
      </template>
      <el-empty v-else-if="!loading" description="暂无数据" />
    </div>
  </el-drawer>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { getBalanceDrilldown } from '../api/balances'
import { expenseStatusType, formatAmount, formatDateTime } from '../utils/format'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  projectId: { type: String, default: '' },
  subjectCode: { type: String, default: '' },
  subjectName: { type: String, default: '' }
})

const emit = defineEmits(['update:modelValue'])

const loading = ref(false)
const error = ref('')
const data = ref(null)
let requestSeq = 0

const drawerTitle = computed(() => {
  const name = data.value?.subjectName || props.subjectName || ''
  const code = data.value?.subjectCode || props.subjectCode || ''
  return `余额构成明细 · ${name}（${code}）`
})

async function load() {
  if (!props.projectId || !props.subjectCode) {
    return
  }
  const seq = ++requestSeq
  loading.value = true
  error.value = ''
  try {
    const response = await getBalanceDrilldown(props.projectId, props.subjectCode)
    if (seq !== requestSeq) {
      return
    }
    data.value = response.data
  } catch (err) {
    if (seq !== requestSeq) {
      return
    }
    data.value = null
    error.value = err.response?.data?.message || '余额明细加载失败'
  } finally {
    if (seq === requestSeq) {
      loading.value = false
    }
  }
}

watch(
  () => [props.modelValue, props.projectId, props.subjectCode],
  ([visible]) => {
    if (visible && props.projectId && props.subjectCode) {
      data.value = null
      load()
    }
  },
  { immediate: true }
)
</script>

<style scoped>
.drawer-body {
  min-height: 200px;
}

.drawer-error {
  display: flex;
  align-items: center;
  gap: 12px;
  color: #f56c6c;
  padding: 16px 0;
}

.summary-row {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
  padding: 12px;
  background: #f5f7fa;
  border-radius: 4px;
  margin-bottom: 20px;
}

.summary-label {
  font-size: 12px;
  color: #909399;
  margin-bottom: 4px;
}

.summary-value {
  font-size: 15px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}

.section-title {
  font-size: 14px;
  font-weight: 600;
  margin: 16px 0 8px;
}
</style>
