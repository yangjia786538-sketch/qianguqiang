<template>
  <Dialog v-model="dialogVisible" :title="dialogTitle" width="520px">
    <el-form
      ref="formRef"
      v-loading="formLoading"
      :model="formData"
      :rules="formRules"
      label-width="90px"
    >
      <el-form-item label="登录账号" prop="username">
        <el-input
          v-model="formData.username"
          :disabled="formType === 'update'"
          maxlength="30"
          placeholder="4～30 位字母或数字"
        />
      </el-form-item>
      <el-form-item label="姓名" prop="nickname">
        <el-input v-model="formData.nickname" maxlength="30" placeholder="填写工作人员姓名" />
      </el-form-item>
      <el-form-item label="手机号" prop="mobile">
        <el-input v-model="formData.mobile" maxlength="11" placeholder="选填，方便联系" />
      </el-form-item>
      <el-form-item v-if="formType === 'create'" label="登录密码" prop="password">
        <el-input
          v-model="formData.password"
          type="password"
          show-password
          autocomplete="new-password"
          placeholder="设置 4～16 位登录密码"
        />
      </el-form-item>
      <el-form-item label="备注" prop="remark">
        <el-input
          v-model="formData.remark"
          type="textarea"
          :rows="2"
          maxlength="500"
          placeholder="选填，例如负责的场次"
        />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="dialogVisible = false">取消</el-button>
      <el-button :loading="formLoading" type="primary" @click="submitForm">保存</el-button>
    </template>
  </Dialog>
</template>
<script setup lang="ts">
import type { FormInstance, FormRules } from 'element-plus'
import * as UserApi from '@/api/system/user'

defineOptions({ name: 'SystemUserForm' })
const message = useMessage()
const dialogVisible = ref(false)
const dialogTitle = ref('')
const formLoading = ref(false)
const formType = ref('create')
// Hidden legacy fields are preserved when editing; removing their controls must not erase data.
const emptyForm = () => ({
  id: undefined as number | undefined,
  username: '',
  nickname: '',
  mobile: '',
  password: '',
  remark: ''
})
const formData = ref<Record<string, any>>(emptyForm())
const formRef = ref<FormInstance>()
let openVersion = 0
watch(dialogVisible, (visible) => {
  if (!visible) openVersion++
})
const formRules: FormRules = {
  username: [
    {
      required: true,
      pattern: /^[A-Za-z0-9]{4,30}$/,
      message: '请输入 4～30 位字母或数字账号',
      trigger: 'blur'
    }
  ],
  nickname: [{ required: true, message: '请填写员工姓名', trigger: 'blur' }],
  password: [{ required: true, min: 4, max: 16, message: '请输入 4～16 位密码', trigger: 'blur' }],
  mobile: [{ pattern: /^1[3-9]\d{9}$/, message: '请输入正确的手机号', trigger: 'blur' }]
}
const emit = defineEmits<{ success: []; created: [row: UserApi.UserVO] }>()
async function open(type: string, id?: number) {
  const version = ++openVersion
  formLoading.value = false
  formType.value = type
  dialogTitle.value = type === 'create' ? '新增员工' : '编辑员工'
  formData.value = emptyForm()
  dialogVisible.value = true
  await nextTick()
  if (version !== openVersion || !dialogVisible.value) return
  formRef.value?.clearValidate()
  if (id === undefined) return
  formLoading.value = true
  try {
    const data = await UserApi.getUser(id)
    if (version === openVersion && dialogVisible.value) formData.value = { ...data, password: '' }
  } finally {
    if (version === openVersion) formLoading.value = false
  }
}
async function submitForm() {
  const version = openVersion
  if (!(await formRef.value?.validate())) return
  if (version !== openVersion || !dialogVisible.value) return
  formLoading.value = true
  try {
    const data = { ...formData.value }
    if (formType.value === 'create') {
      const id = await UserApi.createUser(data as unknown as UserApi.UserVO)
      emit('success')
      if (version !== openVersion || !dialogVisible.value) return
      dialogVisible.value = false
      message.success('员工账号已创建，请设置工作权限')
      emit('created', { ...data, id } as UserApi.UserVO)
    } else {
      delete data.password
      await UserApi.updateUser(data as unknown as UserApi.UserVO)
      emit('success')
      if (version !== openVersion || !dialogVisible.value) return
      dialogVisible.value = false
      message.success('员工信息已保存')
    }
  } finally {
    if (version === openVersion) formLoading.value = false
  }
}
defineExpose({ open })
</script>
