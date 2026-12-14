<template>
  <div class="dashboard">
    <el-row :gutter="16">
      <el-col :span="6">
        <div class="stat-card">
          <div class="stat-label">项目数</div>
          <div class="stat-value">{{ summary.projectCount }}</div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="stat-card">
          <div class="stat-label">已批准预算合计</div>
          <div class="stat-value amount">¥{{ formatAmount(summary.approvedBudgetTotal) }}</div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="stat-card">
          <div class="stat-label">可用余额合计</div>
          <div class="stat-value amount">¥{{ formatAmount(summary.availableBalanceTotal) }}</div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="stat-card">
          <div class="stat-label">待办数</div>
          <div class="stat-value">{{ summary.pendingCount }}<span class="stat-hint">（占位）</span></div>
        </div>
      </el-col>
    </el-row>
  </div>
</template>

<script setup>
import { onMounted, reactive } from 'vue'
import { fetchSummary } from '../api/dashboard'
import { formatAmount } from '../utils/format'

const summary = reactive({
  projectCount: 0,
  approvedBudgetTotal: 0,
  availableBalanceTotal: 0,
  pendingCount: 0
})

onMounted(async () => {
  const { data } = await fetchSummary()
  Object.assign(summary, data)
})
</script>

<style scoped>
.stat-card {
  background: #fff;
  border-radius: 4px;
  padding: 20px;
  min-height: 104px;
}

.stat-label {
  color: #909399;
  font-size: 14px;
  margin-bottom: 12px;
}

.stat-value {
  font-size: 24px;
  font-weight: 600;
  color: #303133;
}

.stat-hint {
  font-size: 12px;
  font-weight: 400;
  color: #909399;
  margin-left: 4px;
}
</style>
