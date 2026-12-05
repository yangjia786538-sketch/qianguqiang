<template>
  <!-- #ifdef H5 -->
  <view class="nav-space" />
  <view class="ticket-nav">
    <view v-for="item in items" :key="item.key" class="nav-item" :class="{ selected: current === item.key }" role="button" tabindex="0" :aria-label="item.label" :aria-current="current === item.key ? 'page' : undefined" @tap="select(item)" @keydown.enter="select(item)" @keydown.space.prevent="select(item)">
      <view class="nav-icon"><TicketIcon :name="'nav-' + item.icon" :active="current === item.key" :size="44" /></view>
      <text class="nav-label">{{ item.label }}</text>
    </view>
  </view>
  <!-- #endif -->
</template>
<script setup>
import TicketIcon from './TicketIcon.vue';
import { ref } from 'vue';
const props = defineProps({ current: { type: String, required: true } });
const switching = ref(false);
const items = [
  { key: 'home', label: '首页', icon: 'home' },
  { key: 'tickets', label: '购票', icon: 'ticket' },
  { key: 'support', label: '客服', icon: 'support' },
  { key: 'mine', label: '我的', icon: 'mine' },
];
function select(item) {
  if (item.key === props.current || switching.value) return;
  switching.value = true;
  uni.switchTab({
    url: '/pages/ticket/' + item.key,
    fail: () => uni.showToast({ title: '页面打开失败，请重试', icon: 'none' }),
    complete: () => { switching.value = false; },
  });
}
</script>
<style scoped>
.nav-space {
  height: calc(108rpx + env(safe-area-inset-bottom));
}

.ticket-nav {
  position: fixed;
  z-index: 90;
  bottom: 0;
  left: 0;
  right: 0;
  display: flex;
  padding: 10rpx 20rpx calc(10rpx + env(safe-area-inset-bottom));
  border-top: 1rpx solid #EFEFF2;
  background: #FFFFFF;
}

.nav-item {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4rpx;
  color: #86909C;
  font-size: 20rpx;
  line-height: 1.4;
}

.nav-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 52rpx;
  height: 44rpx;
}

.nav-label {
  font-weight: 400;
}

.ticket-nav .selected {
  color: #B32424;
}

.ticket-nav .selected .nav-label {
  font-weight: 600;
}

.nav-item:focus-visible {
  outline: 2px solid #B32424;
  outline-offset: 2px;
  border-radius: 10rpx;
}
</style>
