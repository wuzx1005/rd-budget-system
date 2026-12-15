<template>
  <div class="balance-panel">
    <template v-if="loading">
      <el-skeleton :rows="2" animated />
    </template>
    <div v-else-if="error" class="panel-state error-state">
      <span>{{ error }}</span>
      <el-button size="small" @click="$emit('retry')">重试</el-button>
    </div>
    <div v-else-if="!balance" class="panel-state">
      <span class="text-muted">选择项目与科目后查看实时余额</span>
    </div>
    <div v-else class="balance-grid">
      <div class="balance-card" role="button" tabindex="0" @click="$emit('open-detail')" @keyup.enter="$emit('open-detail')">
        <div class="card-label">预算额</div>
        <div class="card-value">¥{{ formatAmount(balance.adjustedBudget) }}</div>
      </div>
      <div class="balance-card" role="button" tabindex="0" @click="$emit('open-detail')" @keyup.enter="$emit('open-detail')">
        <div class="card-label">已占用+已发生</div>
        <div class="card-value">¥{{ formatAmount(balance.used) }}</div>
        <div class="card-sub text-muted">
          占用 ¥{{ formatAmount(balance.occupied) }} · 已发生 ¥{{ formatAmount(balance.incurred) }}
        </div>
      </div>
      <div class="balance-card available-card" role="button" tabindex="0" @click="$emit('open-detail')" @keyup.enter="$emit('open-detail')">
        <div class="card-label">可用余额</div>
        <div class="card-value available-value" :class="{ 'negative': availableNegative }">
          ¥{{ formatAmount(balance.available) }}
        </div>
        <div v-if="availableNegative" class="over-spent">
          <el-tag type="danger" size="small">已超支 ¥{{ formatAmount(balance.overSpent) }}</el-tag>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { formatAmount } from '../utils/format'

const props = defineProps({
  balance: { type: Object, default: null },
  loading: { type: Boolean, default: false },
  error: { type: String, default: '' }
})

defineEmits(['retry', 'open-detail'])

const availableNegative = computed(() => {
  if (!props.balance) {
    return false
  }
  return Boolean(props.balance.overSpentFlag) || Number(props.balance.available || 0) < 0
})
</script>

<style scoped>
.balance-panel {
  margin-bottom: 16px;
}

.panel-state {
  display: flex;
  align-items: center;
  gap: 12px;
  min-height: 72px;
  padding: 16px;
  border: 1px dashed #dcdfe6;
  border-radius: 4px;
  color: #606266;
}

.error-state {
  color: #f56c6c;
  border-color: #fbc4c4;
}

.balance-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 16px;
}

.balance-card {
  padding: 16px 20px;
  border: 1px solid #ebeef5;
  border-radius: 6px;
  background: #fafcff;
  cursor: pointer;
  transition: border-color 0.2s, box-shadow 0.2s;
}

.balance-card:hover {
  border-color: #409eff;
  box-shadow: 0 2px 8px rgba(64, 158, 255, 0.12);
}

.card-label {
  font-size: 13px;
  color: #909399;
  margin-bottom: 8px;
}

.card-value {
  font-size: 20px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
  color: #303133;
}

.available-value {
  font-size: 24px;
  font-weight: 700;
}

.card-sub {
  margin-top: 6px;
}

.over-spent {
  margin-top: 8px;
}
</style>
