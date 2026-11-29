<template>
  <ContentWrap>
    <div class="mb-6 flex items-center gap-4">
      <div class="flex h-12 w-12 items-center justify-center rounded-xl bg-blue-50 text-blue-600">
        <Icon icon="ep:document" :size="24" />
      </div>
      <div>
        <h1 class="m-0 text-xl font-semibold">销售订单</h1>
        <p class="mb-0 mt-2 text-sm text-gray-500">鸡蛋商城的销售订单管理</p>
      </div>
    </div>
    <el-empty description="销售订单管理暂未启用" :image-size="110" />
  </ContentWrap>
</template>

<script setup lang="ts">
defineOptions({ name: 'EggMallOrders' })
</script>
