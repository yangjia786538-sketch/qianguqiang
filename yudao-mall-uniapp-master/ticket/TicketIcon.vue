<template><view class="ticket-icon" :style="{ width: size + 'rpx', height: size + 'rpx' }"><image :src="'/static/ticket/icons/' + name + (light ? '-light' : active ? '-active' : '') + '.png'" mode="aspectFit" /></view></template>
<script setup>
defineProps({ name: { type: String, default: 'ticket' }, size: { type: Number, default: 44 }, active: Boolean, light: Boolean });
</script>
<style scoped>
.ticket-icon { display: inline-flex; flex-shrink: 0; vertical-align: middle; }.ticket-icon image { width: 100%; height: 100%; }
</style>
