<template>
  <el-form
    ref="formLogin"
    :model="loginForm"
    :rules="rules"
    class="login-form"
    label-position="top"
    size="large"
    @submit.prevent="getCode"
  >
    <el-form-item><LoginFormTitle class="w-full" /></el-form-item>
    <el-form-item prop="username">
      <el-input
        v-model="loginForm.username"
        aria-label="账号"
        placeholder="请输入账号"
        autocomplete="username"
        :prefix-icon="iconAvatar"
      />
    </el-form-item>
    <el-form-item prop="password">
      <el-input
        v-model="loginForm.password"
        aria-label="密码"
        placeholder="请输入密码"
        autocomplete="current-password"
        :prefix-icon="iconLock"
        type="password"
        show-password
        @keyup.enter.stop="getCode"
      />
    </el-form-item>
    <el-form-item>
      <el-button :loading="loginLoading" class="w-full" type="primary" @click="getCode"
        >登录</el-button
      >
    </el-form-item>
    <el-alert v-if="loginError" :title="loginError" type="error" :closable="false" show-icon />
    <Verify
      v-if="captchaEnabled"
      ref="verify"
      captchaType="blockPuzzle"
      :imgSize="{ width: '400px', height: '200px' }"
      mode="pop"
      @success="handleLogin"
    />
  </el-form>
</template>
<script lang="ts" setup>
import LoginFormTitle from './LoginFormTitle.vue'
import { useIcon } from '@/hooks/web/useIcon'
import * as authUtil from '@/utils/auth'
import * as LoginApi from '@/api/login'
import { resolveLoginRedirect, useFormValid } from './useLogin'

defineOptions({ name: 'LoginForm' })
const iconAvatar = useIcon({ icon: 'ep:avatar' })
const iconLock = useIcon({ icon: 'ep:lock' })
const formLogin = ref()
const { validForm } = useFormValid(formLogin)
const { currentRoute, push } = useRouter()
const verify = ref()
const loginLoading = ref(false)
const loginError = ref('')
const captchaEnabled = import.meta.env.VITE_APP_CAPTCHA_ENABLE !== 'false'
const rules = { username: [required], password: [required] }
const loginForm = reactive({ username: authUtil.getLoginForm()?.username || '', password: '' })
const tenantId = Number(import.meta.env.VITE_QGQ_TENANT_ID || '1')
const getCode = async () => {
  if (loginLoading.value || !(await validForm().catch(() => false))) return
  authUtil.setTenantId(tenantId)
  if (captchaEnabled) verify.value.show()
  else await handleLogin({})
}
const handleLogin = async (params: { captchaVerification?: string }) => {
  if (loginLoading.value) return
  loginLoading.value = true
  loginError.value = ''
  try {
    authUtil.setTenantId(tenantId)
    if (!(await validForm().catch(() => false))) return
    const result = await LoginApi.login({
      ...loginForm,
      captchaVerification: params.captchaVerification || ''
    })
    if (!result) return
    authUtil.removeLoginForm()
    authUtil.setToken(result)
    const redirect = currentRoute.value.query.redirect
    await push(resolveLoginRedirect(typeof redirect === 'string' ? redirect : '/tickets'))
  } catch (error) {
    loginError.value = error instanceof Error ? error.message : '登录失败，请检查账号密码后重试'
  } finally {
    loginLoading.value = false
  }
}
</script>
