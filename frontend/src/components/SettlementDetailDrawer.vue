<template>
  <el-drawer
    :model-value="modelValue"
    :size="drawerSize"
    :title="title"
    destroy-on-close
    @update:model-value="emit('update:modelValue', $event)"
  >
    <div v-loading="loading" class="drawer-body">
      <template v-if="settlement">
        <el-descriptions :column="2" border size="small" class="summary-desc">
          <el-descriptions-item label="项目">
            {{ settlement.projectId }} {{ settlement.projectName }}
          </el-descriptions-item>
          <el-descriptions-item label="结算单号">#{{ settlement.settlementId }}</el-descriptions-item>
          <el-descriptions-item label="预算总额">¥{{ formatAmount(settlement.budgetTotal) }}</el-descriptions-item>
          <el-descriptions-item label="调整累计">
            <span :class="{ negative: Number(settlement.adjustmentTotal) < 0 }">
              {{ signedAmount(settlement.adjustmentTotal) }}
            </span>
          </el-descriptions-item>
          <el-descriptions-item label="调整后预算">¥{{ formatAmount(settlement.adjustedBudgetTotal) }}</el-descriptions-item>
          <el-descriptions-item label="实际发生">¥{{ formatAmount(settlement.actualTotal) }}</el-descriptions-item>
          <el-descriptions-item label="结余">
            <span class="amount" :class="{ negative: isOverspend }">¥{{ formatAmount(settlement.balance) }}</span>
            <el-tag v-if="isOverspend" type="danger" size="small" class="overspend-tag">超支</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="生成人">{{ settlement.createdBy || '—' }}</el-descriptions-item>
          <el-descriptions-item label="生成时间">{{ formatDateTime(settlement.createdAt) }}</el-descriptions-item>
          <el-descriptions-item label="项目当前状态">
            <el-tag :type="projectStatusType(settlement.projectStatus)" size="small">
              {{ settlement.projectStatus }}
            </el-tag>
          </el-descriptions-item>
        </el-descriptions>

        <div class="section-title">科目明细</div>
        <el-table :data="details" border size="small" show-summary :summary-method="summaryMethod">
          <el-table-column prop="subjectCode" label="科目编码" width="100" fixed="left" />
          <el-table-column prop="subjectName" label="科目名称" min-width="110" show-overflow-tooltip />
          <el-table-column label="预算额" min-width="100" align="right">
            <template #default="{ row }">¥{{ formatAmount(row.budgetAmount) }}</template>
          </el-table-column>
          <el-table-column label="调整累计" min-width="100" align="right">
            <template #default="{ row }">
              <span :class="{ negative: Number(row.adjustmentTotal) < 0 }">
                {{ signedAmount(row.adjustmentTotal) }}
              </span>
            </template>
          </el-table-column>
          <el-table-column label="调整后预算" min-width="105" align="right">
            <template #default="{ row }">¥{{ formatAmount(row.adjustedBudget) }}</template>
          </el-table-column>
          <el-table-column label="占用" min-width="95" align="right">
            <template #default="{ row }">¥{{ formatAmount(row.occupied) }}</template>
          </el-table-column>
          <el-table-column label="实际发生" min-width="100" align="right">
            <template #default="{ row }">¥{{ formatAmount(row.actualTotal) }}</template>
          </el-table-column>
          <el-table-column label="结余" min-width="105" align="right">
            <template #default="{ row }">
              <span class="amount" :class="{ negative: Number(row.balance) < 0 }">
                ¥{{ formatAmount(row.balance) }}
              </span>
            </template>
          </el-table-column>
        </el-table>
      </template>
      <el-empty v-else-if="!loading" description="暂无结算单数据" />
    </div>
    <template v-if="canReopen" #footer>
      <div class="drawer-footer">
        <el-button type="warning" @click="emit('reopen', settlement)">重开结算</el-button>
      </div>
    </template>
  </el-drawer>
</template>

<script setup>
import { computed } from 'vue'
import { formatAmount, formatDateTime, projectStatusType } from '../utils/format'

const props = defineProps({
  modelValue: {
    type: Boolean,
    default: false
  },
  settlement: {
    type: Object,
    default: null
  },
  loading: {
    type: Boolean,
    default: false
  }
})

const emit = defineEmits(['update:modelValue', 'reopen'])

const drawerSize = '60%'

const title = computed(() => {
  if (!props.settlement) {
    return '结算单明细'
  }
  return `结算单明细 · #${props.settlement.settlementId}`
})

const details = computed(() => props.settlement?.details || [])

const isOverspend = computed(() => Number(props.settlement?.balance ?? 0) < 0)

const canReopen = computed(() => (
  props.settlement?.projectStatus === '已结算' && props.settlement?.effective === true
))

function signedAmount(value) {
  const number = Number(value ?? 0)
  const prefix = number > 0 ? '+' : number < 0 ? '-' : ''
  return `${prefix}¥${formatAmount(Math.abs(number))}`
}

function summaryMethod({ columns }) {
  if (!props.settlement) {
    return []
  }
  const totals = details.value.reduce((accumulator, item) => {
    accumulator.budgetAmount += Number(item.budgetAmount || 0)
    accumulator.adjustmentTotal += Number(item.adjustmentTotal || 0)
    accumulator.adjustedBudget += Number(item.adjustedBudget || 0)
    accumulator.occupied += Number(item.occupied || 0)
    accumulator.actualTotal += Number(item.actualTotal || 0)
    accumulator.balance += Number(item.balance || 0)
    return accumulator
  }, {
    budgetAmount: 0,
    adjustmentTotal: 0,
    adjustedBudget: 0,
    occupied: 0,
    actualTotal: 0,
    balance: 0
  })
  const values = {
    科目编码: '合计',
    科目名称: '',
    预算额: `¥${formatAmount(totals.budgetAmount)}`,
    调整累计: signedAmount(totals.adjustmentTotal),
    调整后预算: `¥${formatAmount(totals.adjustedBudget)}`,
    占用: `¥${formatAmount(totals.occupied)}`,
    实际发生: `¥${formatAmount(totals.actualTotal)}`,
    结余: `¥${formatAmount(totals.balance)}`
  }
  return columns.map((column) => values[column.label] ?? '')
}
</script>

<style scoped>
.drawer-body {
  min-height: 200px;
}

.summary-desc {
  margin-bottom: 16px;
}

.section-title {
  font-size: 14px;
  font-weight: 600;
  color: #303133;
  margin-bottom: 10px;
}

.overspend-tag {
  margin-left: 6px;
}

.drawer-footer {
  display: flex;
  justify-content: flex-end;
}
</style>
