<script setup>
// The ticket entry deliberately initializes only its own catalog and login flow.
</script>
<style>
@import "./ticket/eternal-theme.css";
page { --brand: #7c2827; background: #f8f2e8; color: #392D27; font-family: -apple-system, BlinkMacSystemFont, 'PingFang SC', 'Microsoft YaHei', sans-serif; font-size: 28rpx; }
.page { padding: 32rpx; padding-bottom: calc(44rpx + env(safe-area-inset-bottom)); }
.card { background: white; border-radius: 28rpx; overflow: hidden; margin-bottom: 24rpx; border: 1rpx solid #EBE1D2; }
.muted { color: #8A7B69; font-size: 24rpx; line-height: 1.7; }
.empty { padding: 88rpx 28rpx; text-align: center; color: #8A7B69; line-height: 1.8; }
.primary { background: #7c2827 !important; color: #fff !important; border-radius: 18rpx; font-weight: 600; }
.page-heading { display: block; font-size: 46rpx; font-weight: 700; letter-spacing: -1rpx; }
.eyebrow { display: block; color: #A18A64; font-size: 20rpx; letter-spacing: 4rpx; font-weight: 600; }
.section-head { display: flex; justify-content: space-between; align-items: center; margin: 36rpx 0 24rpx; }
.section-title { font-size: 34rpx; font-weight: 700; }
.section-link { font-size: 24rpx; color: #8A7B69; padding: 12rpx 0 12rpx 20rpx; }
button { font-size: 28rpx; }
button::after { border: none; }

.cover-fallback { height: 100%; display: flex; flex-direction: column; justify-content: center; align-items: center; gap: 20rpx; background: radial-gradient(ellipse at 90% 10%,#AE916A,#625342 78%); color: #F8EBD5; }.cover-fallback text:first-child { font-size: 58rpx; letter-spacing: 12rpx; font-weight: 600; }.cover-fallback text:last-child { font-size: 18rpx; letter-spacing: 4rpx; color: #D8BF9A; }
/* #ifdef H5 */
/* H5 uses TicketNav; WeChat keeps the native tabBar from pages.json. */
uni-tabbar { display: none !important; }
/* #endif */
.simulation-notice { background: #FFF5E4; border: 1rpx solid #F1DAB3; color: #98651D; border-radius: 16rpx; padding: 22rpx 26rpx; margin-bottom: 24rpx; font-size: 24rpx; line-height: 1.7; }

/* Warm paper, cinnabar and restrained gold run through the booking flow. */
.page-heading,.section-title,.product-name,.experience-name { font-family: 'Songti SC','STSong','SimSun',serif; letter-spacing: 2rpx; }
.cover-fallback { background: linear-gradient(145deg,#b49b73,#625342); color:#fff4df; }
.card { box-shadow:0 8rpx 24rpx #67503905; border-radius:20rpx; }

</style>
