<script setup>
// #ifdef MP-WEIXIN
// Runtime signals are best effort. Never include page parameters, user data or raw exceptions.
function recordRuntime(event, reason) {
  try {
    const route = getCurrentPages().slice(-1)[0]?.route || '';
    const page = /^pages\/ticket\/[a-z]+$/.test(route) ? route : 'other';
    const type = String(reason?.name || reason || '').match(/^(TypeError|RangeError|ReferenceError|SyntaxError|Error)\b/)?.[1] || 'unknown';
    wx.getRealtimeLogManager?.().warn('ticket-runtime', event, page, type);
  } catch { /* Logging is unavailable on some clients. */ }
}
if (typeof wx !== 'undefined') {
  wx.onError?.(message => recordRuntime('error', message));
  wx.onUnhandledRejection?.(event => recordRuntime('rejection', event?.reason));
  wx.onMemoryWarning?.(() => recordRuntime('memory'));
}
// #endif
</script>
<style>
@import "./ticket/eternal-theme.css";

page {
  --brand: #B32424;
  background: #F5F6F7;
  color: #1D2129;
  font-family: -apple-system, BlinkMacSystemFont, 'PingFang SC', 'Hiragino Sans GB', 'HarmonyOS Sans SC', 'Noto Sans SC', 'Helvetica Neue', sans-serif;
  font-size: 28rpx;
  -webkit-font-smoothing: antialiased;
}

.page {
  padding: 24rpx;
  padding-bottom: calc(48rpx + env(safe-area-inset-bottom));
}

.muted {
  color: #86909C;
  font-size: 24rpx;
  line-height: 1.65;
}

.empty {
  padding: 88rpx 32rpx;
  text-align: center;
  color: #86909C;
  line-height: 1.8;
}

.page-heading {
  display: block;
  font-size: 38rpx;
  font-weight: 600;
  color: #1D2129;
  line-height: 1.35;
}

.section-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin: 28rpx 0 18rpx;
}

.section-title {
  font-size: 30rpx;
  font-weight: 600;
  color: #1D2129;
}

.section-link {
  font-size: 24rpx;
  color: #86909C;
  padding: 8rpx 0 8rpx 16rpx;
}

button {
  font-size: 28rpx;
  font-family: inherit;
}

button::after {
  border: none;
}

/* #ifdef H5 */
/* H5 uses TicketNav; WeChat keeps the native tabBar from pages.json. */
uni-tabbar {
  display: none !important;
}
/* #endif */

.simulation-notice {
  background: #FFFFFF;
  color: #86909C;
  border-radius: 14rpx;
  padding: 16rpx 22rpx;
  margin-bottom: 20rpx;
  font-size: 22rpx;
  line-height: 1.5;
}
</style>
