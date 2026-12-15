<template>
  <el-dialog
    :model-value="modelValue"
    title="科目余额不足"
    width="480px"
    :close-on-click-modal="false"
    @update:model-value="emit('update:modelValue', $event)"
  >
    <div class="insufficient-content">
      <div class="row">
        <span class="label">科目：</span>
        <span>{{ subjectName }}（{{ subjectCode }}）</span>
      </div>
      <div class="row two-col">
        <span><span class="label">可用余额：</span>¥{{ formatAmount(available) }}</span>
        <span><span class="label">本次申请额：</span>¥{{ formatAmount(amount) }}</span>
      </div>
      <div class="row gap-row">
        <span class="label">缺口金额：</span>
        <span class="gap-amount">¥{{ formatAmount(gap) }}</span>
      </div>
    </div>
    <template #footer>
      <div class="dialog-footer">
        <el-button type="primary" @click="onRemediate('科目调剂')">科目调剂</el-button>
        <el-button @click="onRemediate('预算变更')">预算变更</el-button>
        <el-button v-if="!hardBlockEnabled" link type="primary" @click="onContinue">
          暂不处理，继续提交
        </el-button>
        <el-button v-else @click="onCancel">取消</el-button>
      </div>
    </template>
  </el-dialog>
</template>

<script setup>
import { formatAmount } from '../utils/format'

defineProps({
  modelValue: { type: Boolean, default: false },
  subjectName: { type: String, default: '' },
  subjectCode: { type: String, default: '' },
  available: { type: [Number, String], default: 0 },
  amount: { type: [Number, String], default: 0 },
  gap: { type: [Number, String], default: 0 },
  hardBlockEnabled: { type: Boolean, default: false }
})

const emit = defineEmits(['update:modelValue', 'remediate', 'continue-submit', 'cancel'])

function close() {
  emit('update:modelValue', false)
}

function onRemediate(type) {
  close()
  emit('remediate', type)
}

function onContinue() {
  close()
  emit('continue-submit')
}

function onCancel() {
  close()
  emit('cancel')
}
</script>

<style scoped>
.insufficient-content {
  line-height: 1.9;
}

.row + .row {
  margin-top: 4px;
}

.two-col {
  display: flex;
  gap: 24px;
  flex-wrap: wrap;
}

.label {
  color: #606266;
}

.gap-row {
  margin-top: 8px;
  font-weight: 600;
}

.gap-amount {
  color: #f56c6c;
  font-size: 18px;
  font-weight: 700;
}

.dialog-footer {
  display: flex;
  justify-content: flex-end;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
</style>
