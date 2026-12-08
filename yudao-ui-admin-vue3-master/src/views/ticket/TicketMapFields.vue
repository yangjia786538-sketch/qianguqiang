<template>
  <div class="ticket-map-fields">
    <div class="map-upload">
      <label>景区图 <span>选填</span></label>
      <UploadImg v-model="mapUrl" width="100%" height="112px" optimize-image :image-max-edge="3200">
        <template #empty><Picture /><span>上传景区图</span></template>
      </UploadImg>
    </div>
    <div class="map-upload">
      <label>座位图 <span>选填</span></label>
      <UploadImg
        v-model="seatMapUrl"
        width="100%"
        height="112px"
        optimize-image
        :image-max-edge="3200"
      >
        <template #empty><Picture /><span>上传座位图</span></template>
      </UploadImg>
    </div>
    <p>仅用于这款门票，所有场次和票档共用。JPG / PNG，5MB 以内，可预览、替换或移除。</p>
  </div>
</template>
<script setup lang="ts">
import { Picture } from '@element-plus/icons-vue'
import { UploadImg } from '@/components/UploadFile'
const mapUrl = defineModel<string>('mapUrl', { default: '' })
const seatMapUrl = defineModel<string>('seatMapUrl', { default: '' })
</script>
<style scoped>
.ticket-map-fields {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}
.map-upload label {
  display: block;
  margin-bottom: 8px;
  font-size: 13px;
  font-weight: 500;
  color: var(--el-text-color-primary);
}
.map-upload label span {
  margin-left: 4px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
  font-weight: 400;
}
.ticket-map-fields p {
  grid-column: 1 / -1;
  margin: 0;
  color: var(--el-text-color-secondary);
  font-size: 12px;
  line-height: 1.6;
}
</style>
