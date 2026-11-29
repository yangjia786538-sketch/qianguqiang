<template><view class="page"><text class="muted">正在打开购票页面…</text></view></template>
<script setup>
import { onLoad } from '@dcloudio/uni-app';
onLoad(params => { const query=Object.entries(params).filter(([key])=>['id','scheduleId','month'].includes(key)).map(([key,value])=>key+'='+encodeURIComponent(value)).join('&');uni.redirectTo({url:'/pages/ticket/buy?'+query}); });
</script>
