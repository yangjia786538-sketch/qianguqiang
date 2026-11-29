<template>
  <view class="page support-page">
    <view v-if="error" class="card empty"><text>{{ error }}</text><button @tap="load">重新加载</button></view>
    <view v-else-if="loading" class="card empty">正在加载…</view>
    <view v-else-if="!supports.length" class="card empty">暂未配置客服，请联系现场工作人员。</view>
    <view v-else class="card contacts">
      <view v-for="s in supports" :key="s.id" class="contact-row">
        <view class="contact-icon"><TicketIcon :name="s.kind === 'PHONE' ? 'phone' : 'support'" :size="38" /></view>
        <view class="contact-copy"><text class="contact-name">{{ s.name }}</text><text v-if="s.kind === 'PHONE'" class="contact-number">{{ s.value }}</text></view>
        <button v-if="s.kind === 'PHONE'" class="contact-action" @tap="phone(s.value)">拨打<text>›</text></button>
        <button v-else-if="s.kind === 'WECHAT_QR'" class="contact-action" @tap="preview(s.value)">查看二维码<text>›</text></button>
        <button v-else-if="s.kind === 'NATIVE'" class="contact-action" open-type="contact">在线咨询<text>›</text></button>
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
async function load() { if (loading.value) return; loading.value = true; error.value = ''; try { supports.value = (await loadCatalog()).supports; } catch (e) { error.value = e.message; } finally { loading.value = false; uni.stopPullDownRefresh(); } }
const phone = value => uni.makePhoneCall({ phoneNumber: value });
const preview = value => uni.previewImage({ urls: [value] });
onShow(load); onPullDownRefresh(load);
</script>
<style scoped>
.support-page.page { min-height:100vh;box-sizing:border-box;padding:24rpx 28rpx;background:#f8f5ef;color:#49372c; }
.contacts.card { padding:0 24rpx;background:#fffcf8;border:1rpx solid #e8dfd2;border-radius:18rpx;box-shadow:none;margin:0; }
.contact-row { display:flex;align-items:center;gap:18rpx;min-height:112rpx;padding:14rpx 0;box-sizing:border-box;border-bottom:1rpx solid #eee5d9; }
.contact-row:last-child { border-bottom:0; }
.contact-icon { display:flex;align-items:center;justify-content:center;width:48rpx;flex-shrink:0; }
.contact-copy { flex:1;min-width:0; }
.contact-name { display:block;font-size:27rpx;line-height:1.5;word-break:break-all; }
.contact-number { display:block;color:#a08c76;font-size:23rpx;line-height:1.5;margin-top:4rpx; }
.contact-action { display:flex;align-items:center;justify-content:center;gap:12rpx;flex-shrink:0;margin:0;padding:8rpx 0 8rpx 10rpx;background:transparent;color:#873b32;font-size:23rpx;line-height:1.6;border-radius:8rpx; }
.contact-action text { color:#b09b83;font-size:27rpx; }
.contact-action:active { opacity:.65; }
.empty { background:#fffcf8;border:1rpx solid #e8dfd2;border-radius:18rpx;font-size:24rpx; }
</style>
