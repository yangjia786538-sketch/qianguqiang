<template>
  <div class="ticket-navigation" :class="{ collapsed }"
    ><div class="navigation-caption" v-if="!collapsed">业务管理</div
    ><div class="navigation-items"
      ><button
        v-for="item in items"
        :key="item.key"
        type="button"
        :title="item.label"
        :class="{ active: isWorkbench && ticketSection === item.key }"
        @click="navigate(item.key)"
        ><component :is="item.icon" /><span v-if="!collapsed">{{ item.label }}</span></button
      ></div
    ><div v-if="settings.length" class="settings-group"
      ><button
        type="button"
        :title="'系统设置'"
        :class="{ active: !isWorkbench }"
        @click="settingsOpen = !settingsOpen"
        ><Setting /><span v-if="!collapsed">系统设置</span
        ><ArrowDown v-if="!collapsed" class="chevron" :class="{ open: settingsOpen }" /></button
      ><div v-if="settingsOpen" class="settings-items"
        ><button
          v-for="item in settings"
          :key="item.path"
          type="button"
          :title="item.label"
          :class="{ active: route.path === item.path }"
          @click="router.push(item.path)"
          ><span v-if="collapsed">{{ item.label.slice(0, 2) }}</span
          ><span v-else>{{ item.label }}</span></button
        ></div
      ></div
    ></div
  >
</template>
<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  Shop,
  Picture,
  Document,
  Ticket,
  Calendar,
  List,
  Service,
  Setting,
  ArrowDown,
  CreditCard
} from '@element-plus/icons-vue'
import { checkPermi } from '@/utils/permission'
import { usePermissionStore } from '@/store/modules/permission'
import { pathResolve } from '@/utils/routerHelper'
import { ticketSection, navigateTicketSection, type TicketSection } from '@/config/ticketNavigation'
defineProps<{ collapsed: boolean }>()
const route = useRoute(),
  router = useRouter(),
  permissionStore = usePermissionStore()
const settingsOpen = ref(false)
const isWorkbench = computed(() => route.path === '/tickets' || route.name === 'TicketWorkbench')
const items = computed(() =>
  [
    {
      key: 'channels' as const,
      label: '小程序管理',
      icon: Shop,
      permission: 'ticket:config:query'
    },
    {
      key: 'home' as const,
      label: '首页设置',
      icon: Picture,
      permission: 'ticket:config:query'
    },
    {
      key: 'agreements' as const,
      label: '协议管理',
      icon: Document,
      permission: 'ticket:config:query'
    },
    {
      key: 'products' as const,
      label: '门票商品',
      icon: Ticket,
      permission: 'ticket:config:query'
    },
    {
      key: 'calendar' as const,
      label: '价格日历',
      icon: Calendar,
      permission: 'ticket:config:query'
    },
    { key: 'users' as const, label: '用户管理', icon: List, permission: 'ticket:order:query' },
    { key: 'reports' as const, label: '订单查看', icon: List, permission: 'ticket:order:query' },
    { key: 'orders' as const, label: '订单管理', icon: List, permission: 'ticket:order:query' },
    { key: 'refunds' as const, label: '退款记录', icon: List, permission: 'ticket:refund:query' },
    {
      key: 'supports' as const,
      label: '客服设置',
      icon: Service,
      permission: 'ticket:config:query'
    },
    {
      key: 'payments' as const,
      label: '微信支付',
      icon: CreditCard,
      permission: 'ticket:payment:query'
    }
  ].filter((item) => checkPermi([item.permission]))
)
const settings = computed(() => {
  const result: { path: string; label: string }[] = []
  function collect(routes: AppRouteRecordRaw[], parent = '/') {
    for (const item of routes) {
      if (item.meta?.hidden) continue
      const path = pathResolve(parent, item.path)
      if (/^\/pay(?:\/|$)/.test(path)) continue
      if (item.children?.length) collect(item.children, path)
      else if (path !== '/tickets' && item.name !== 'TicketWorkbench' && item.meta?.title)
        result.push({ path, label: String(item.meta.title) })
    }
  }
  collect(permissionStore.getRouters)
  return result
})
async function navigate(section: TicketSection) {
  if (isWorkbench.value) await navigateTicketSection(section)
  else await router.push({ path: '/tickets', query: { view: section } })
}
</script>
<style scoped lang="scss">
.ticket-navigation {
  display: flex;
  flex-direction: column;
  min-height: 100%;
  padding: 22px 12px;
  box-sizing: border-box;
  background: #fff;
  color: #56786c;
}
.navigation-caption {
  font-size: 11px;
  letter-spacing: 2px;
  color: #9ab5ab;
  padding: 0 16px 15px;
}
.navigation-items {
  display: grid;
  gap: 7px;
}
.ticket-navigation button {
  display: flex;
  align-items: center;
  gap: 12px;
  width: 100%;
  min-height: 44px;
  padding: 11px 15px;
  text-align: left;
  border: 0;
  border-radius: 8px;
  background: transparent;
  color: #56786c;
  font-size: 13px;
  cursor: pointer;
  transition:
    background 0.15s,
    color 0.15s;
}
.ticket-navigation button svg {
  width: 19px;
  height: 19px;
  flex-shrink: 0;
}
.ticket-navigation button:hover {
  background: #f6fcfa;
  color: #6cd3ad;
}
.ticket-navigation button.active {
  background: #effaf6;
  color: var(--el-color-primary);
  font-weight: 600;
}
.settings-group {
  margin-top: auto;
  padding-top: 20px;
  border-top: 1px solid #edf6f3;
}
.settings-group > button {
  color: #81a799;
}
.settings-group .chevron {
  margin-left: auto;
  width: 14px;
  transition: transform 0.15s;
  transform: rotate(-90deg);
}
.settings-group .chevron.open {
  transform: rotate(0);
}
.settings-items {
  display: grid;
  gap: 3px;
  padding-top: 7px;
}
.settings-items button {
  padding-left: 46px;
  font-size: 12px;
  min-height: 36px;
}
.collapsed {
  padding: 20px 8px;
}
.collapsed button {
  justify-content: center;
  padding: 12px 5px;
}
.collapsed .settings-items button {
  font-size: 10px;
  padding: 8px 0;
}
.collapsed .settings-group {
  margin-top: 30px;
}
</style>
