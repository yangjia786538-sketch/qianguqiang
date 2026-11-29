<script lang="ts" setup>
import { ElMessageBox } from 'element-plus'

import avatarImg from '@/assets/imgs/avatar.gif'
import { useDesign } from '@/hooks/web/useDesign'
import { useUserStore } from '@/store/modules/user'
import LockPage from './components/LockPage.vue'
import { useLockStore } from '@/store/modules/lock'

defineOptions({ name: 'UserInfo' })

const { t } = useI18n()

const { push, replace } = useRouter()

const userStore = useUserStore()

const { getPrefixCls } = useDesign()

const prefixCls = getPrefixCls('user-info')

const avatar = computed(() => userStore.user.avatar || avatarImg)
const userName = computed(() => userStore.user.nickname ?? 'Admin')

// 锁定屏幕
const lockStore = useLockStore()
const getIsLock = computed(() => lockStore.getLockInfo?.isLock ?? false)
const loginOut = async () => {
  try {
    await ElMessageBox.confirm(t('common.loginOutMessage'), t('common.reminder'), {
      confirmButtonText: t('common.ok'),
      cancelButtonText: t('common.cancel'),
      type: 'warning'
    })
  } catch {
    return
  }
  // 登出接口失败时本地登录态（含标签页）已清理，同样回到登录页
  await userStore.loginOut().catch(() => {})
  replace('/login?redirect=/index')
}
const toProfile = async () => {
  push('/user/profile')
}
</script>

<template>
  <ElDropdown class="header-action" :class="prefixCls" trigger="click">
    <button type="button" class="account-trigger" aria-label="账户菜单">
      <ElAvatar :src="avatar" alt="" class="!w-28px !h-28px rounded-[50%]" />
      <span class="pl-[5px] text-14px text-[var(--top-header-text-color)] <lg:hidden">
        {{ userName }}
      </span>
      <Icon icon="ep:arrow-down" :size="12" class="account-chevron" />
    </button>
    <template #dropdown>
      <!-- 点击整项（含图标、空白）及键盘 Enter 均触发，与退出项一致 -->
      <ElDropdownMenu>
        <ElDropdownItem @click="toProfile">
          <Icon icon="ep:user" />
          <div>个人信息</div>
        </ElDropdownItem>
        <ElDropdownItem divided @click="loginOut">
          <Icon icon="ep:switch-button" />
          <div>{{ t('common.loginOut') }}</div>
        </ElDropdownItem>
      </ElDropdownMenu>
    </template>
  </ElDropdown>

  <teleport to="body">
    <transition name="fade-bottom" mode="out-in">
      <LockPage v-if="getIsLock" />
    </transition>
  </teleport>
</template>

<style scoped lang="scss">
.account-trigger {
  display: flex;
  align-items: center;
  gap: 6px;
  height: 100%;
  padding: 0 10px;
  border: 0;
  background: transparent;
  color: var(--top-header-text-color);
  cursor: pointer;
  font: inherit;
}
.account-trigger:focus-visible {
  outline: 2px solid var(--el-color-primary);
  outline-offset: -3px;
  border-radius: 8px;
}
.account-chevron {
  margin-left: 3px;
  color: #91a69d;
}

.fade-bottom-enter-active,
.fade-bottom-leave-active {
  transition:
    opacity 0.25s,
    transform 0.3s;
}

.fade-bottom-enter-from {
  opacity: 0;
  transform: translateY(-10%);
}

.fade-bottom-leave-to {
  opacity: 0;
  transform: translateY(10%);
}
</style>
