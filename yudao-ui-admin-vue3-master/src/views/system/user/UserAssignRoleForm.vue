<template>
  <Dialog v-model="dialogVisible" title="员工工作权限" width="520px">
    <el-form ref="formRef" v-loading="formLoading" :model="formData" label-width="90px">
      <el-form-item label="员工">
        <span>{{ formData.nickname }}（{{ formData.username }}）</span>
      </el-form-item>
      <el-alert
        v-if="hasLegacyRoles"
        title="此账号使用原有权限。选择并保存新身份后，将替换原有权限。"
        type="warning"
        :closable="false"
        class="mb-16px"
      />
      <el-form-item
        label="工作身份"
        prop="roleId"
        :rules="[{ required: true, message: '请选择工作身份', trigger: 'change' }]"
      >
        <el-select v-model="formData.roleId" placeholder="请选择工作身份" style="width: 100%">
          <el-option
            v-for="role in roleOptions"
            :key="role.id"
            :label="role.label"
            :value="role.id"
          />
        </el-select>
      </el-form-item>
      <el-alert :title="roleDescription" type="info" :closable="false" show-icon />
    </el-form>
    <template #footer>
      <el-button @click="dialogVisible = false">取消</el-button>
      <el-button
        :disabled="roleOptions.length === 0"
        :loading="formLoading"
        type="primary"
        @click="submitForm"
        >保存权限</el-button
      >
    </template>
  </Dialog>
</template>
<script setup lang="ts">
import type { FormInstance } from 'element-plus'
import * as PermissionApi from '@/api/system/permission'
import type { UserVO } from '@/api/system/user'
import * as RoleApi from '@/api/system/role'
import { getSelectedStaffRole, getStaffRoleOptions, PICKER_ROLE_CODE } from '@/config/staffAccess'
import { useUserStore } from '@/store/modules/user'

defineOptions({ name: 'SystemUserAssignRoleForm' })
const message = useMessage()
const userStore = useUserStore()
const dialogVisible = ref(false)
const formLoading = ref(false)
const formRef = ref<FormInstance>()
const formData = reactive({
  id: -1,
  username: '',
  nickname: '',
  roleId: undefined as number | undefined
})
const roleOptions = ref<ReturnType<typeof getStaffRoleOptions>>([])
const hasLegacyRoles = ref(false)
let openVersion = 0
watch(dialogVisible, (visible) => {
  if (!visible) openVersion++
})
const selectedRole = computed(() => roleOptions.value.find((role) => role.id === formData.roleId))
const roleDescription = computed(() =>
  selectedRole.value?.code === PICKER_ROLE_CODE
    ? '取票员：查询购票订单、核对取票信息、确认现场交票。'
    : selectedRole.value
      ? '管理员：管理票务、员工账号、小程序、客服和支付设置。'
      : '请选择该员工需要使用的工作权限。'
)
const emit = defineEmits<{ success: [] }>()
async function open(row: UserVO) {
  if (row.id === userStore.getUser.id) {
    message.warning('请使用其他管理员账号调整当前账号的权限。')
    return
  }
  const version = ++openVersion
  Object.assign(formData, {
    id: row.id,
    username: row.username,
    nickname: row.nickname,
    roleId: undefined
  })
  hasLegacyRoles.value = false
  roleOptions.value = []
  dialogVisible.value = true
  formLoading.value = true
  try {
    const [roleIds, roles] = await Promise.all([
      PermissionApi.getUserRoleList(row.id),
      RoleApi.getSimpleRoleList()
    ])
    if (version !== openVersion || !dialogVisible.value) return
    roleOptions.value = getStaffRoleOptions(roles)
    formData.roleId = getSelectedStaffRole(roleIds, roles)
    hasLegacyRoles.value = roleIds.length > 0 && formData.roleId === undefined
    await nextTick()
    formRef.value?.clearValidate()
  } finally {
    if (version === openVersion) formLoading.value = false
  }
}
async function submitForm() {
  const version = openVersion
  if (!(await formRef.value?.validate()) || !selectedRole.value) return
  if (version !== openVersion || !dialogVisible.value) return
  const userId = formData.id
  const roleId = selectedRole.value.id
  formLoading.value = true
  try {
    await PermissionApi.assignUserRole({ userId, roleIds: [roleId] })
    emit('success')
    if (version !== openVersion || !dialogVisible.value) return
    message.success('员工工作权限已保存')
    dialogVisible.value = false
  } finally {
    if (version === openVersion) formLoading.value = false
  }
}
defineExpose({ open })
</script>
