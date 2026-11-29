<template>
  <ContentWrap>
    <div class="staff-header">
      <div>
        <h2>员工账号</h2>
        <p>为工作人员单独开通账号，按工作权限使用后台。</p>
      </div>
      <el-button v-hasPermi="['system:user:create']" type="primary" @click="openForm('create')">
        新增员工
      </el-button>
    </div>
    <el-form ref="queryFormRef" :model="queryParams" inline @submit.prevent="handleQuery">
      <el-form-item label="登录账号" prop="username">
        <el-input
          v-model="queryParams.username"
          placeholder="输入登录账号"
          clearable
          @keyup.enter="handleQuery"
        />
      </el-form-item>
      <el-form-item label="手机号" prop="mobile">
        <el-input
          v-model="queryParams.mobile"
          placeholder="输入手机号"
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
          <el-option label="启用" :value="0" />
          <el-option label="停用" :value="1" />
        </el-select>
      </el-form-item>
      <el-form-item>
        <el-button type="primary" @click="handleQuery">查询</el-button>
        <el-button @click="resetQuery">重置</el-button>
      </el-form-item>
    </el-form>
    <el-table v-loading="loading" :data="list" row-key="id">
      <el-table-column label="登录账号" prop="username" min-width="150" show-overflow-tooltip />
      <el-table-column label="姓名" prop="nickname" min-width="130" show-overflow-tooltip />
      <el-table-column label="手机号" prop="mobile" min-width="140" />
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <el-switch
            :model-value="row.status === 0"
            :disabled="
              row.id === currentUserId ||
              changingId !== undefined ||
              !checkPermi(['system:user:update'])
            "
            :loading="changingId === row.id"
            :aria-label="row.username + '账号启停'"
            @change="(value) => changeStatus(row, !!value)"
          />
        </template>
      </el-table-column>
      <el-table-column label="操作" min-width="230">
        <template #default="{ row }">
          <el-button
            v-hasPermi="['system:user:update']"
            type="primary"
            link
            @click="openForm('update', row.id)"
            >编辑</el-button
          >
          <el-button
            v-hasPermi="['system:permission:assign-user-role']"
            :disabled="row.id === currentUserId"
            type="primary"
            link
            @click="assignRoleFormRef.open(row)"
            >工作权限</el-button
          >
          <el-button
            v-hasPermi="['system:user:update-password']"
            type="primary"
            link
            @click="resetPassword(row)"
            >重置密码</el-button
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
  <UserForm ref="formRef" @success="getList" @created="handleCreated" />
  <UserAssignRoleForm ref="assignRoleFormRef" @success="getList" />
</template>
<script setup lang="ts">
import { ElMessageBox } from 'element-plus'
import { checkPermi } from '@/utils/permission'
import { useUserStore } from '@/store/modules/user'
import * as UserApi from '@/api/system/user'
import UserForm from './UserForm.vue'
import UserAssignRoleForm from './UserAssignRoleForm.vue'

defineOptions({ name: 'SystemUser' })
const message = useMessage()
const userStore = useUserStore()
const currentUserId = computed(() => userStore.getUser.id)
const loading = ref(false)
const total = ref(0)
const list = ref<UserApi.UserVO[]>([])
const changingId = ref<number>()
const formRef = ref<InstanceType<typeof UserForm>>()
const assignRoleFormRef = ref<InstanceType<typeof UserAssignRoleForm>>()
const queryFormRef = ref()
const queryParams = reactive({
  pageNo: 1,
  pageSize: 10,
  username: '',
  mobile: '',
  status: undefined as number | undefined
})
async function getList() {
  loading.value = true
  try {
    const data = await UserApi.getUserPage(queryParams)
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
function openForm(type: string, id?: number) {
  formRef.value?.open(type, id)
}
function handleCreated(row: UserApi.UserVO) {
  if (checkPermi(['system:permission:assign-user-role'])) assignRoleFormRef.value?.open(row)
  else message.warning('员工账号已创建，请联系管理员设置工作权限。')
}
async function changeStatus(row: UserApi.UserVO, enabled: boolean) {
  if (row.id === currentUserId.value || changingId.value !== undefined) return
  changingId.value = row.id
  try {
    try {
      await message.confirm(`确认${enabled ? '启用' : '停用'}员工账号“${row.username}”？`)
    } catch {
      return
    }
    await UserApi.updateUserStatus(row.id, enabled ? 0 : 1)
    await getList()
  } finally {
    changingId.value = undefined
  }
}
async function resetPassword(row: UserApi.UserVO) {
  let password: string
  try {
    const result = await ElMessageBox.prompt(`请输入员工“${row.username}”的新密码`, '重置密码', {
      inputType: 'password',
      confirmButtonText: '保存',
      cancelButtonText: '取消',
      inputValidator: (value) =>
        (!!value && value.length >= 4 && value.length <= 16) || '请输入 4～16 位密码'
    })
    password = result.value
  } catch {
    return
  }
  await UserApi.resetUserPassword(row.id, password)
  message.success('密码已重置')
}
onMounted(getList)
</script>
<style scoped>
.staff-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 20px;
  margin-bottom: 22px;
}
.staff-header h2 {
  margin: 0 0 8px;
}
.staff-header p {
  margin: 0;
  color: #64748b;
}
@media (max-width: 640px) {
  .staff-header {
    align-items: flex-start;
  }
}
</style>
