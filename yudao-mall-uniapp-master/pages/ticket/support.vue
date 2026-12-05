<template>
  <view class="page support-page">

    <view v-if="error" class="card empty-card">
      <text class="empty-msg">{{ error }}</text>
      <button class="retry-btn" @tap="load">重新加载</button>
    </view>
    <view v-else-if="loading" class="card empty-card">
      <text class="empty-msg">正在加载客服方式…</text>
    </view>
    <view v-else-if="!supports.length" class="card empty-card">
      <text class="empty-msg">暂未配置客服，请联系现场工作人员。</text>
    </view>
    <view v-else class="card contacts">
      <view v-for="s in supports" :key="s.id" class="contact-row">
        <view class="contact-icon"><TicketIcon :name="s.kind === 'PHONE' ? 'phone' : 'support'" :size="36" /></view>
        <view class="contact-copy">
          <text class="contact-name">{{ s.name }}</text>
          <text v-if="s.kind === 'PHONE'" class="contact-number">{{ s.value }}</text>
        </view>
        <button v-if="s.kind === 'PHONE'" class="contact-action" @tap="phone(s.value)"><text>拨打</text></button>
        <button v-else-if="s.kind === 'NATIVE'" class="contact-action" open-type="contact"><text>联系</text></button>
      </view>
    </view>

    <!-- #ifdef H5 -->
    <TicketNav current="support" />
    <!-- #endif -->
  </view>
</template>
<script setup>
// #ifdef H5
import TicketNav from '@/ticket/TicketNav.vue';
// #endif
import { ref } from 'vue';
import { onShow, onPullDownRefresh } from '@dcloudio/uni-app';
import { loadCatalog } from '@/ticket/api';
import TicketIcon from '@/ticket/TicketIcon.vue';
const supports = ref([]); const error = ref(''); const loading = ref(false);
async function load() { if (loading.value) return; loading.value = true; error.value = ''; try { supports.value = ((await loadCatalog()).supports || []).filter(s => s.kind === 'PHONE' || s.kind === 'NATIVE'); } catch (e) { error.value = e.message; } finally { loading.value = false; uni.stopPullDownRefresh(); } }
const phone = value => uni.makePhoneCall({ phoneNumber: value });
onShow(load); onPullDownRefresh(load);
</script>
<style scoped>
.support-page.page {
  min-height: 100vh;
  box-sizing: border-box;
  padding: 32rpx 28rpx calc(56rpx + env(safe-area-inset-bottom));
  background: #F5F6F7;
  color: #1D2129;
}

.card {
  background: #FFFFFF;
  border-radius: 20rpx;
  border: 0;
  box-shadow: none;
}

.empty-card {
  padding: 88rpx 36rpx;
  text-align: center;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 24rpx;
}

.empty-msg {
  color: #86909C;
  font-size: 25rpx;
  line-height: 1.7;
}

.retry-btn {
  margin: 0;
  padding: 0 36rpx;
  height: 68rpx;
  line-height: 68rpx;
  border-radius: 34rpx;
  background: #FFF6F6;
  color: #B32424;
  font-size: 25rpx;
  font-weight: 500;
}

.contacts.card {
  padding: 6rpx 30rpx;
  margin-bottom: 0;
}

.contact-row {
  display: flex;
  align-items: center;
  gap: 20rpx;
  min-height: 116rpx;
  padding: 20rpx 0;
  box-sizing: border-box;
  border-bottom: 1rpx solid #F2F3F5;
}

.contact-row:last-child {
  border-bottom: 0;
}

.contact-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 60rpx;
  height: 60rpx;
  border-radius: 50%;
  background: #F5F6F7;
  flex-shrink: 0;
}

.contact-copy {
  flex: 1;
  min-width: 0;
}

.contact-name {
  display: block;
  font-size: 28rpx;
  font-weight: 500;
  color: #1D2129;
  line-height: 1.4;
  word-break: break-all;
}

.contact-number,
.contact-sub {
  display: block;
  color: #86909C;
  font-size: 23rpx;
  line-height: 1.45;
  margin-top: 6rpx;
  font-variant-numeric: tabular-nums;
}

.contact-action {
  display: inline-flex;
  align-items: center;
  gap: 8rpx;
  flex-shrink: 0;
  margin: 0;
  padding: 13rpx 24rpx;
  border-radius: 30rpx;
  background: #FBF3F2;
  color: #B32424;
  font-size: 23rpx;
  font-weight: 400;
  line-height: 1.4;
}

.contact-action:active {
  opacity: 0.6;
}

</style>
