<template>
  <view class="home-page" :class="{'still-home':!home.motion}">
    <view class="stage-art-frame"><image class="stage-art" :src="imageFailed || !home.bannerUrl ? defaultPoster : home.bannerUrl" :style="imageStyle" mode="aspectFill" aria-hidden="true" @load="imageLoaded" @error="imageFailed=true" /></view>
    <view class="stage-shade" />
    <view v-if="home.showTitle" class="stage-header" :style="{ paddingTop: topInset + 'px' }"><view class="brand-pill"><text class="brand-text">{{ home.title }}</text></view></view>
    <view class="stage-mist mist-one" /><view class="stage-mist mist-two" />
    <view class="stage-glow" />
    <view class="embers" aria-hidden="true"><view v-for="n in 9" :key="n" class="ember" :style="{ left: (9 + n * 9) + '%', animationDelay: (-n * 1.7) + 's', animationDuration: (8 + n % 4) + 's' }" /></view>
    <view class="stage-action">
      <text v-if="home.showSubtitle" class="stage-caption">{{ home.subtitle }}</text>
      <button class="purchase-entry" :loading="opening" :disabled="opening" aria-label="购买门票" @tap="purchase"><text class="purchase-label">{{ home.buttonText }}</text><text class="purchase-arrow">→</text></button>
    </view>
    <!-- #ifdef H5 -->
    <TicketNav current="home" />
    <!-- #endif -->
  </view>
</template>
<script setup>
// #ifdef H5
import TicketNav from '@/ticket/TicketNav.vue';
// #endif
import { ref, computed } from 'vue';
import { onShow, onHide, onResize } from '@dcloudio/uni-app';
import { loadCatalog } from '@/ticket/api';
import { readHomeCache, saveHomeCache } from '@/ticket/home-cache';
const defaultPoster='/static/ticket/art/changan-hero-v1.jpg';
const home=ref({bannerUrl:'',title:'千古情',subtitle:'赴一场穿越千年的相遇',showTitle:true,showSubtitle:true,imagePosition:50,motion:true,buttonText:'购买门票',targetProductId:null,...readHomeCache()});
const imageFailed=ref(false), natural=ref(null);
const windowInfo=uni.getWindowInfo ? uni.getWindowInfo() : uni.getSystemInfoSync();
const viewport=ref({width:windowInfo.windowWidth,height:windowInfo.windowHeight});
const imageStyle=computed(()=>{const v=viewport.value,n=natural.value;const position=home.value.imagePosition;
 if(!n || !v.width || !v.height)return {width:'100%',height:'100%'};
 const scale=Math.max(v.width/n.width,v.height/n.height);
 return {width:(n.width*scale)+'px',height:(n.height*scale)+'px',left:'50%',top:position+'%',transform:'translate(-50%,-'+position+'%)'};
});
function imageLoaded(event){if(event.detail.width>0 && event.detail.height>0)natural.value={width:event.detail.width,height:event.detail.height};}
onResize(event=>{viewport.value={width:event.size.windowWidth,height:event.size.windowHeight};});
const opening = ref(false);
const topInset = ref(windowInfo.statusBarHeight || 20);
let active = false;
onShow(async () => {
  active = true; opening.value = false;
  uni.showTabBar({ animation: false });
  try { const catalog = await loadCatalog(); if(active){const next=catalog.home || {...home.value,bannerUrl:catalog.channel?.bannerUrl || '',title:catalog.channel?.name || '千古情'};if(next.bannerUrl!==home.value.bannerUrl){imageFailed.value=false;natural.value=null;}home.value={...home.value,...next};saveHomeCache(home.value);} } catch { /* Booking page provides catalog errors and retry without blocking the welcome screen. */ }
});
onHide(() => { active = false; uni.showTabBar({ animation: false }); });
function purchase() {
  if (opening.value) return;
  opening.value = true;
  const target=home.value.targetProductId;
  const navigate=target ? uni.navigateTo : uni.switchTab;
  navigate({ url: target ? '/pages/ticket/buy?id='+encodeURIComponent(target) : '/pages/ticket/tickets', fail: () => uni.showToast({ title: '页面打开失败，请重试', icon: 'none' }), complete: () => { opening.value = false; } });
}
</script>
<style scoped>
.home-page {
  position: relative;
  height: 100vh;
  height: 100dvh;
  min-height: 0;
  overflow: hidden;
  background: #1A0B0D;
  color: #FFFFFF;
}

.stage-art-frame {
  position: absolute;
  inset: 0;
  overflow: hidden;
  animation: stage-breathe 20s ease-in-out infinite alternate;
}

.stage-art {
  position: absolute;
  left: 0;
  top: 0;
  width: 100%;
  height: 100%;
}

.still-home .stage-art-frame,
.still-home .stage-mist,
.still-home .stage-glow,
.still-home .ember {
  animation: none;
}

.still-home .stage-mist,
.still-home .stage-glow,
.still-home .embers {
  display: none;
}

.stage-shade {
  position: absolute;
  inset: 0;
  background: linear-gradient(
    180deg,
    rgba(0, 0, 0, 0.36) 0%,
    rgba(0, 0, 0, 0) 20%,
    rgba(0, 0, 0, 0) 64%,
    rgba(0, 0, 0, 0.72) 100%
  );
  pointer-events: none;
}

.stage-header {
  position: absolute;
  z-index: 2;
  top: 0;
  left: 0;
  right: 0;
  padding-left: 28rpx;
  padding-right: 220rpx;
  box-sizing: border-box;
}

.brand-pill {
  display: inline-flex;
  align-items: center;
  margin-top: 12rpx;
  padding: 10rpx 22rpx;
  border-radius: 999rpx;
  background: rgba(0, 0, 0, 0.36);
  backdrop-filter: blur(10px);
}

.brand-text {
  font-size: 26rpx;
  font-weight: 500;
  color: #FFFFFF;
  letter-spacing: 2rpx;
  line-height: 1.25;
}

.stage-action {
  position: absolute;
  z-index: 3;
  left: 48rpx;
  right: 48rpx;
  bottom: 48rpx;
  text-align: center;
}

.stage-caption {
  display: block;
  font-size: 26rpx;
  font-weight: 400;
  letter-spacing: 4rpx;
  margin-bottom: 28rpx;
  color: rgba(255, 255, 255, 0.9);
  text-shadow: 0 2rpx 10rpx rgba(0, 0, 0, 0.45);
}

.purchase-entry {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 12rpx;
  width: 100%;
  height: 92rpx;
  line-height: 92rpx;
  margin: 0;
  padding: 0 32rpx;
  box-sizing: border-box;
  border-radius: 46rpx;
  background: #FFFFFF;
  color: #1D2129;
  box-shadow: 0 10rpx 28rpx rgba(0, 0, 0, 0.22);
}

.purchase-label {
  font-size: 31rpx;
  font-weight: 600;
  letter-spacing: 3rpx;
}

.purchase-arrow {
  font-size: 30rpx;
  font-weight: 400;
}

.purchase-entry:active {
  opacity: 0.92;
}

.purchase-entry[disabled] {
  color: #1D2129;
  opacity: 0.7;
}

.stage-mist,
.stage-glow,
.embers {
  display: none;
}

@keyframes stage-breathe {
  from { transform: scale(1.0); }
  to { transform: scale(1.03); }
}

@media (prefers-reduced-motion: reduce) {
  .stage-art-frame {
    animation: none;
  }
}

@media (max-height: 600px) {
  .home-page { min-height: 0; }
  .stage-caption { margin-bottom: 18rpx; font-size: 24rpx; }
  .stage-action { bottom: 28rpx; }
  .purchase-entry { height: 84rpx; line-height: 84rpx; }
}

/* #ifdef H5 */
.home-page {
  height: calc(100vh - 108rpx - env(safe-area-inset-bottom));
  height: calc(100dvh - 108rpx - env(safe-area-inset-bottom));
}
/* #endif */
</style>
