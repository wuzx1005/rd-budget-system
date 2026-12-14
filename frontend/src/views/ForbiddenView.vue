<template>
  <div class="forbidden">
    <div class="code">403</div>
    <div class="message">当前角色无权访问该页面</div>
    <el-button type="primary" @click="router.replace('/dashboard')">返回首页</el-button>
  </div>
</template>

<script setup>
import { useRouter } from 'vue-router'

const router = useRouter()
</script>

<style scoped>
.forbidden {
  background: #fff;
  border-radius: 4px;
  min-height: 420px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 16px;
}

.code {
  font-size: 64px;
  font-weight: 700;
  color: #409eff;
}

.message {
  font-size: 16px;
  color: #606266;
}
</style>
