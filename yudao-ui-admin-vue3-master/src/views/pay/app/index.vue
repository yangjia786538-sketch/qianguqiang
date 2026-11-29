<template>
  <ContentWrap>
    <div class="wechat-header">
      <div>
        <h2>微信支付设置</h2>
        <p>为购票小程序配置微信支付，同一商户号可用于多个小程序。</p>
      </div>
      <el-button v-hasPermi="['pay:app:create']" type="primary" @click="formRef.open('create')"
        >新增支付应用</el-button
      >
    </div>
    <el-form ref="queryFormRef" :model="queryParams" inline @submit.prevent="handleQuery">
      <el-form-item label="应用名称" prop="name">
        <el-input
          v-model="queryParams.name"
          placeholder="输入支付应用名称"
          clearable
          @keyup.enter="handleQuery"
        />
      </el-form-item>
      <el-form-item label="状态" prop="status">
        <el-select
          v-model="queryParams.status"
          placeholder="全部状态"
          clearable
          style="width: 130px"
        >
          <el-option label="启用" :value="0" /><el-option label="停用" :value="1" />
        </el-select>
      </el-form-item>
      <el-form-item
        ><el-button type="primary" @click="handleQuery">查询</el-button
        ><el-button @click="resetQuery">重置</el-button></el-form-item
      >
    </el-form>
    <el-table v-loading="loading" :data="list" row-key="id">
      <el-table-column label="应用名称" prop="name" min-width="160" show-overflow-tooltip />
      <el-table-column label="支付应用标识" prop="appKey" min-width="180" show-overflow-tooltip />
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <el-switch
            :model-value="row.status === 0"
            :disabled="changingId !== undefined || !checkPermi(['pay:app:update'])"
            :loading="changingId === row.id"
            :aria-label="row.name + '支付应用启停'"
            @change="(value) => changeStatus(row, !!value)"
          />
        </template>
      </el-table-column>
      <el-table-column label="微信小程序支付" min-width="160">
        <template #default="{ row }">
          <el-tag :type="row.channelCodes?.includes(WECHAT_MINI_CHANNEL) ? 'success' : 'info'">{{
            row.channelCodes?.includes(WECHAT_MINI_CHANNEL) ? '已配置' : '未配置'
          }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" min-width="220">
        <template #default="{ row }">
          <el-button
            v-hasPermi="['pay:channel:create', 'pay:channel:update']"
            type="primary"
            link
            @click="weixinFormRef.open(row.id)"
            >配置微信支付</el-button
          >
          <el-button
            v-hasPermi="['pay:app:update']"
            type="primary"
            link
            @click="formRef.open('update', row.id)"
            >编辑应用</el-button
          >
        </template>
      </el-table-column>
    </el-table>
    <Pagination
      :total="total"
      v-model:page="queryParams.pageNo"
      v-model:limit="queryParams.pageSize"
      @pagination="getList"
    />
  </ContentWrap>
  <AppForm ref="formRef" @success="getList" />
  <WeixinChannelForm ref="weixinFormRef" @success="getList" />
</template>
<script setup lang="ts">
import * as AppApi from '@/api/pay/app'
import { checkPermi } from '@/utils/permission'
import { WECHAT_MINI_CHANNEL } from '@/config/wechatPay'
import AppForm from './components/AppForm.vue'
import WeixinChannelForm from './components/channel/WeixinChannelForm.vue'

defineOptions({ name: 'PayApp' })
const message = useMessage()
const loading = ref(false)
const total = ref(0)
const list = ref<(AppApi.AppVO & { channelCodes?: string[] })[]>([])
const changingId = ref<number>()
const formRef = ref<InstanceType<typeof AppForm>>()
const weixinFormRef = ref<InstanceType<typeof WeixinChannelForm>>()
const queryFormRef = ref()
const queryParams = reactive({
  pageNo: 1,
  pageSize: 10,
  name: '',
  status: undefined as number | undefined
})
async function getList() {
  loading.value = true
  try {
    const data = await AppApi.getAppPage(queryParams)
    list.value = data.list
    total.value = data.total
  } finally {
    loading.value = false
  }
}
function handleQuery() {
  queryParams.pageNo = 1
  getList()
}
function resetQuery() {
  queryFormRef.value?.resetFields()
  handleQuery()
}
async function changeStatus(row: AppApi.AppVO, enabled: boolean) {
  if (changingId.value !== undefined) return
  changingId.value = row.id
  try {
    try {
      await message.confirm(`确认${enabled ? '启用' : '停用'}支付应用“${row.name}”？`)
    } catch {
      return
    }
    await AppApi.changeAppStatus({ id: row.id, status: enabled ? 0 : 1 })
    await getList()
  } finally {
    changingId.value = undefined
  }
}
onMounted(getList)
</script>
<style scoped>
.wechat-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20px;
  margin-bottom: 22px;
}
.wechat-header h2 {
  margin: 0 0 8px;
}
.wechat-header p {
  margin: 0;
  color: #64748b;
}
</style>
