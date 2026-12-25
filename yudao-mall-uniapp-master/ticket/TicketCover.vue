<template>
  <view class="cover-frame">
    <image v-if="current" :key="current" :src="current" :mode="mode" lazy-load
      class="art" @error="failed.push(current)" />
    <view v-else class="cover-mark" aria-hidden="true">
      <TicketIcon name="ticket" light :size="56" />
    </view>
  </view>
</template>
<script setup>
import { computed, ref, watch } from 'vue';
import TicketIcon from './TicketIcon.vue';

const props = defineProps({
  src: String,
  banner: String,
  mode: {type: String, default: 'aspectFit'},
});
const failed = ref([]);
const current = computed(() => [props.src, props.banner].find(url => url && !failed.value.includes(url)));
watch(() => [props.src, props.banner], () => { failed.value = []; });
</script>
<style scoped>
.cover-frame, .art, .cover-mark {
  width: 100%;
  height: 100%;
  display: block;
}
.cover-mark {
  display: flex;
  align-items: center;
  justify-content: center;
  background: radial-gradient(ellipse at 25% 0%, #ba5541, #721d23 62%, #38151c);
}
</style>
