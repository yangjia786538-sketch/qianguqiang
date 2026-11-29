<template>
  <view class="home-page" :class="{'still-home':!home.motion}">
    <view class="stage-art-frame"><image class="stage-art" :src="imageFailed || !home.bannerUrl ? defaultPoster : home.bannerUrl" :style="imageStyle" mode="aspectFill" aria-hidden="true" @load="imageLoaded" @error="imageFailed=true" /></view>
    <view class="stage-shade" />
    <view v-if="home.showTitle" class="stage-header" :style="{ paddingTop: topInset + 'px' }"><text>{{ home.title }}</text></view>
    <view class="stage-mist mist-one" /><view class="stage-mist mist-two" />
    <view class="stage-glow" />
    <view class="embers" aria-hidden="true"><view v-for="n in 9" :key="n" class="ember" :style="{ left: (9 + n * 9) + '%', animationDelay: (-n * 1.7) + 's', animationDuration: (8 + n % 4) + 's' }" /></view>
    <view class="stage-action">
      <text v-if="home.showSubtitle" class="stage-caption">{{ home.subtitle }}</text>
      <button class="purchase-entry" :loading="opening" :disabled="opening" aria-label="购买门票" @tap="purchase"><text>{{ home.buttonText }}</text><text class="purchase-arrow">⟶</text></button>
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
const defaultPoster='/static/ticket/art/changan-hero-v1.jpg';
const home=ref({bannerUrl:'',title:'千古情',subtitle:'赴一场穿越千年的相遇',showTitle:true,showSubtitle:true,imagePosition:50,motion:true,buttonText:'购买门票',targetProductId:null});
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
  try { const catalog = await loadCatalog(); if(active){const next=catalog.home || {...home.value,bannerUrl:catalog.channel?.bannerUrl || '',title:catalog.channel?.name || '千古情'};if(next.bannerUrl!==home.value.bannerUrl){imageFailed.value=false;natural.value=null;}home.value={...home.value,...next};} } catch { /* Booking page provides catalog errors and retry without blocking the welcome screen. */ }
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
.home-page { position:relative; height:100vh; height:100dvh; min-height:0; overflow:hidden; background:#35090e; color:#f9e5b9; }
.stage-art-frame { position:absolute;inset:0;overflow:hidden;animation:stage-breathe 16s ease-in-out infinite alternate; }
.stage-art { position:absolute;left:0;top:0;width:100%;height:100%; }
.still-home .stage-art-frame,.still-home .stage-mist,.still-home .stage-glow,.still-home .ember { animation:none; }
.still-home .stage-mist,.still-home .stage-glow,.still-home .embers { display:none; }
.stage-shade { position:absolute; inset:0; background:linear-gradient(180deg,#21090d2b 0%,transparent 15%,transparent 73%,#35090e80 86%,#35090e 100%); pointer-events:none; }
.stage-header { position:absolute; z-index:2; top:0; left:0; right:0; padding-left:36rpx; padding-bottom:20rpx; font-size:30rpx; color:#fff3dc; letter-spacing:2rpx; text-shadow:0 2rpx 10rpx #29070b; box-sizing:content-box; }
.stage-header text { display:block; padding-top:18rpx; }
.stage-action { position:absolute; z-index:3; left:46rpx; right:46rpx; bottom:32rpx; text-align:center; }
.stage-caption { display:block; font-family:'Songti SC','STSong','SimSun',serif; font-size:29rpx; letter-spacing:5rpx; margin-bottom:38rpx; color:#f4dfb3; text-shadow:0 2rpx 12rpx #35090e; }
.purchase-entry { display:flex; align-items:center; justify-content:center; gap:26rpx; width:100%; height:102rpx; line-height:102rpx; border:1rpx solid #ffe5a8; border-radius:60rpx; background:linear-gradient(105deg,#d9ad61,#f8e1a2 46%,#d9ad61); color:#4b1017; box-shadow:0 8rpx 36rpx #12040840,inset 0 2rpx 0 #fff2c5; font-family:'Songti SC','STSong','SimSun',serif; font-size:38rpx; font-weight:600; letter-spacing:7rpx; }
.purchase-entry:active { transform:translateY(2rpx); filter:brightness(.96); }
.purchase-entry[disabled] { color:#4b1017; opacity:.8; }
.purchase-arrow { font-family:serif; font-size:45rpx; font-weight:400; letter-spacing:0; }
.stage-mist { position:absolute; pointer-events:none; width:150%; height:18%; left:-25%; top:60%; border-radius:50%; background:radial-gradient(ellipse,#f9c68e20 0%,#eeb1760c 40%,transparent 72%); animation:mist-drift 15s ease-in-out infinite alternate; }
.mist-two { top:68%; opacity:.6; animation-delay:-8s; animation-duration:21s; }
.stage-glow { position:absolute; pointer-events:none; top:53%; left:5%; width:90%; height:25%; background:radial-gradient(ellipse,#efb95e16,transparent 65%); animation:lantern-glow 6s ease-in-out infinite alternate; }
.embers { position:absolute; pointer-events:none; left:0; right:0; top:40%; bottom:20%; overflow:hidden; }
.ember { position:absolute; bottom:-8px; width:3rpx; height:3rpx; background:#ffe0a1; border-radius:50%; opacity:0; box-shadow:0 0 8rpx #f8c56d; animation:ember-rise 10s linear infinite; }
@keyframes stage-breathe { from { transform:scale(1.015); } to { transform:scale(1.045); } }
@keyframes mist-drift { from { transform:translateX(-5%); opacity:.35; } to { transform:translateX(8%); opacity:.8; } }
@keyframes lantern-glow { from { opacity:.35; } to { opacity:.85; } }
@keyframes ember-rise { 0% { transform:translate(0,0); opacity:0; } 18% { opacity:.65; } 75% { opacity:.35; } 100% { transform:translate(-30rpx,-280rpx); opacity:0; } }
@media(prefers-reduced-motion:reduce) { .stage-art-frame,.stage-mist,.stage-glow,.ember { animation:none; } }
@media(max-height:600px) { .home-page { min-height:0; } .stage-caption { margin-bottom:20rpx; font-size:25rpx; } .stage-action { bottom:24rpx; } .purchase-entry { height:88rpx; line-height:88rpx; } }
/* #ifdef H5 */
.home-page { height:calc(100vh - 110rpx - env(safe-area-inset-bottom)); height:calc(100dvh - 110rpx - env(safe-area-inset-bottom)); }
/* #endif */
</style>
