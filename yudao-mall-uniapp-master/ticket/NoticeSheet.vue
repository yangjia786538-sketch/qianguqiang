<template>
  <view v-if="visible" class="sheet-overlay" @tap="$emit('close')">
    <view class="sheet-panel" @tap.stop>
      <view class="sheet-handle" />
      <view class="sheet-header">
        <text class="sheet-title">购票须知</text>
        <button class="sheet-close" hover-class="sheet-close-pressed" @tap="$emit('close')">
          <text class="sheet-close-icon">×</text>
        </button>
      </view>

      <scroll-view class="sheet-scroll" scroll-y :show-scrollbar="false">
        <view class="sheet-content">
          <view v-if="notice.highlights.length || notice.specs.length || notice.paragraphs.length" class="notice-section">
            <text class="section-title">门票说明</text>
            <text v-for="(line, idx) in notice.highlights" :key="'intro-' + idx" class="para-text">{{ line }}</text>

            <view v-if="notice.specs.length" class="spec-card">
              <view
                v-for="(row, idx) in notice.specs"
                :key="row.label + idx"
                class="spec-row"
                :class="{ last: idx === notice.specs.length - 1 }"
              >
                <text class="spec-label">{{ row.label }}</text>
                <text class="spec-value">{{ row.value }}</text>
              </view>
            </view>

            <view v-if="notice.paragraphs.length" class="para-card">
              <text v-for="(para, idx) in notice.paragraphs" :key="idx" class="para-text">{{ para }}</text>
            </view>
          </view>

          <view class="notice-section rules-section">
            <text class="section-title">预订与售后</text>
            <view class="rules-card">
              <view
                v-for="(rule, idx) in notice.rules"
                :key="rule.num"
                class="rule-row"
                :class="{ last: idx === notice.rules.length - 1 }"
              >
                <text class="rule-title">{{ rule.title }}</text>
                <text class="rule-body">{{ rule.body }}</text>
              </view>
            </view>
          </view>
        </view>
      </scroll-view>

      <view class="sheet-footer">
        <button class="confirm-btn" hover-class="confirm-btn-pressed" @tap="$emit('close')">我已知晓</button>
      </view>
    </view>
  </view>
</template>

<script setup>
import { computed } from 'vue';
import { buildNoticeData } from './booking';

const props = defineProps({
  visible: Boolean,
  product: { type: Object, default: null },
});

defineEmits(['close']);

const notice = computed(() => buildNoticeData(props.product));
</script>

<style scoped>
button::after {
  border: 0;
}

.sheet-overlay {
  position: fixed;
  inset: 0;
  background: rgba(20, 16, 14, 0.48);
  z-index: 60;
  display: flex;
  align-items: flex-end;
}

.sheet-panel {
  width: 100%;
  background: #FFFFFF;
  border-radius: 28rpx 28rpx 0 0;
  padding-top: 14rpx;
  box-sizing: border-box;
  max-height: 84vh;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.sheet-handle {
  width: 60rpx;
  height: 6rpx;
  background: #E3DDD4;
  border-radius: 999rpx;
  margin: 0 auto 14rpx;
  flex-shrink: 0;
}

.sheet-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20rpx;
  padding: 0 28rpx 16rpx;
  border-bottom: 1rpx solid #F0EBE3;
  flex-shrink: 0;
}

.sheet-title {
  display: block;
  font-size: 32rpx;
  font-weight: 600;
  color: #1F1D1A;
  line-height: 1.35;
}

.sheet-close {
  width: 64rpx;
  height: 64rpx;
  margin: 0;
  padding: 0;
  border-radius: 50%;
  background: #F6F3EE;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.sheet-close-pressed {
  background: #EDE7DE;
}

.sheet-close-icon {
  font-size: 36rpx;
  color: #7D756C;
  line-height: 1;
  margin-top: -2rpx;
}

.sheet-scroll {
  max-height: 58vh;
  min-height: 0;
}

.sheet-content {
  padding: 20rpx 28rpx;
  display: flex;
  flex-direction: column;
  gap: 24rpx;
}

.notice-section {
  display: flex;
  flex-direction: column;
  gap: 10rpx;
}

.section-title {
  font-size: 26rpx;
  font-weight: 600;
  color: #1F1D1A;
  line-height: 1.35;
}

.spec-card {
  width: 100%;
}

.spec-row {
  display: flex;
  align-items: flex-start;
  gap: 18rpx;
  padding: 14rpx 0;
  border-bottom: 1rpx solid #F0EBE3;
}

.spec-row.last {
  border-bottom: 0;
}

.spec-label {
  width: 120rpx;
  flex-shrink: 0;
  font-size: 24rpx;
  font-weight: 500;
  color: #8A8177;
  line-height: 1.6;
}

.spec-value {
  flex: 1;
  min-width: 0;
  font-size: 24rpx;
  color: #2B2723;
  line-height: 1.65;
  word-break: break-word;
}

.para-card {
  display: flex;
  flex-direction: column;
  gap: 12rpx;
}

.para-text {
  display: block;
  font-size: 24rpx;
  color: #4A423A;
  line-height: 1.7;
  word-break: break-word;
}

.rules-card {
  width: 100%;
}

.rules-section {
  padding-top: 18rpx;
  border-top: 1rpx solid #F0EBE3;
}

.rules-section:first-child {
  padding-top: 0;
  border-top: 0;
}

.rule-row {
  display: flex;
  align-items: flex-start;
  gap: 18rpx;
  padding: 14rpx 0;
  border-bottom: 1rpx solid #F0EBE3;
}

.rule-row.last {
  border-bottom: 0;
}

.rule-title {
  width: 120rpx;
  flex-shrink: 0;
  font-size: 24rpx;
  font-weight: 500;
  color: #8A8177;
  line-height: 1.6;
}

.rule-body {
  flex: 1;
  min-width: 0;
  font-size: 24rpx;
  color: #2B2723;
  line-height: 1.65;
  word-break: break-word;
}

.sheet-footer {
  padding: 14rpx 28rpx calc(16rpx + env(safe-area-inset-bottom));
  border-top: 1rpx solid #F0EBE3;
  background: #FFFFFF;
  flex-shrink: 0;
}

.confirm-btn {
  margin: 0;
  width: 100%;
  height: 78rpx;
  line-height: 78rpx;
  border-radius: 18rpx;
  background: #A82424;
  color: #FFFFFF;
  font-size: 27rpx;
  font-weight: 500;
}

.confirm-btn-pressed {
  background: #8F1D1D;
}
</style>
