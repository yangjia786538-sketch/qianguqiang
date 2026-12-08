<template>
  <view class="detail-page">
    <view v-if="simulatedPayment && product" class="simulation-strip">
      <text class="sim-text">测试模式 · 模拟支付，不会真实扣款</text>
    </view>

    <view v-if="error" class="empty-state">
      <text class="empty-text">{{ error }}</text>
      <button class="retry-button" @tap="load">重新加载</button>
    </view>
    <view v-else-if="!product" class="empty-state">
      <text class="empty-text">正在加载门票…</text>
    </view>
    <template v-else>
      <view class="product-card">
        <image class="product-image" :src="coverFailed || !product.coverUrl ? '/static/ticket/art/changan-hero-v1.jpg' : product.coverUrl" mode="aspectFill" @error="coverFailed=true" />
        <view class="product-info">
          <text class="product-title">{{ title }}</text>
          <text class="product-subtitle">{{ product.experience || '演出门票 · 现场领取纸质票' }}</text>
          <view class="product-meta">
            <view class="meta-pill">
              <view class="meta-dot" />
              <text>{{ product.scheduled ? '可选日期场次' : '指定场次' }}</text>
            </view>
            <text class="meta-note">实名核验取票</text>
          </view>
        </view>
      </view>

      <view id="booking-options" class="selection-card" :class="{ 'pending-selection': product.scheduled && !selectedDate }">
        <template v-if="product.scheduled">
          <view class="block-heading">
            <text class="heading-text">选择日期</text>
            <text class="block-hint tabular">{{ selectedDate || '请选择出行日期' }}</text>
          </view>
          <view class="date-picker-row" :class="{ 'few-dates': quickDates.length <= 3 }">
            <view class="date-strip-wrap">
              <scroll-view class="date-strip" scroll-x>
                <view class="date-strip-inner">
                  <button v-for="cell in quickDates" :key="cell.date" class="date-option" :class="{active:selectedDate===cell.date}" :disabled="!cell.available || loading || busy" @tap="chooseDate(cell)">
                    <text class="date-week">{{ weekday(cell.date) }}</text>
                    <text class="date-number">{{ cell.date.slice(5) }}</text>
                    <text class="date-price">{{ cell.available ? '¥'+money(cell.price)+'起' : '未开售' }}</text>
                  </button>
                </view>
              </scroll-view>
              <view class="date-fade" />
            </view>
            <button class="calendar-entry" @tap="calendarOpen=true">
              <text class="calendar-entry-label">更多</text>
              <text class="calendar-entry-label">日期</text>
              <text class="calendar-entry-arrow">›</text>
            </button>
          </view>
          <view v-if="calendarError" class="inline-error">
            <text>{{ calendarError }}</text>
            <text class="inline-retry" @tap="refresh">重新加载</text>
          </view>
          <view v-if="loading" class="loading-note">正在读取场次与价格…</view>

          <view class="block-heading session-heading">
            <text class="heading-text">选择场次</text>
            <text class="block-hint">演出开始时间</text>
          </view>
          <view v-if="!selectedDate" class="section-placeholder">请先选择出行日期</view>
          <view v-else-if="!times.length" class="section-placeholder">该日期暂无可售场次，请更换日期</view>
          <view v-else class="session-list" :class="{ 'two-sessions': times.length <= 2 }">
            <button v-for="time in times" :key="time" class="session-option" :class="{active:selectedTime===time}" @tap="chooseTime(time)">
              <text class="session-time">{{ time }}</text>
              <text class="session-unit">场</text>
            </button>
          </view>
        </template>

        <view class="block-heading ticket-heading" :class="{ 'first-block': !product.scheduled }">
          <text class="heading-text">选择票档</text>
          <text class="block-hint">{{ product.scheduled && !selectedTime ? '请选择座位区域' : options.length+'个区域可订' }}</text>
        </view>
        <view v-if="mapImages.length" class="ticket-map-actions">
          <button v-for="image in mapImages" :key="image.key" class="ticket-map-button" @tap="previewTicketMap(image.key)">
            <TicketIcon :name="image.icon" :size="32" active />
            <text class="map-button-label">{{ image.label }}</text>
            <text class="map-button-arrow">›</text>
          </button>
        </view>
        <view v-if="product.scheduled && !selectedTime" class="section-placeholder">选择日期、场次后查看区域价格</view>
        <view v-else-if="!options.length" class="section-placeholder">当前场次暂无可售区域</view>
        <view v-else class="ticket-grid" :class="{ 'single-tier': options.length === 1 }">
          <button v-for="option in options" :key="option.product.id" class="ticket-option" :class="{active:selectedProductId===option.product.id}" @tap="selectVariant(option.product.id)">
            <view class="tier-top">
              <text class="ticket-name">{{ ticketName(option.product) }}</text>
              <text v-if="selectedProductId===option.product.id" class="tier-check">✓</text>
              <text v-else-if="option.available <= 5" class="ticket-stock">仅剩{{ option.available }}{{ option.product.unit || '张' }}</text>
            </view>
            <text v-if="hasTicketTypes" class="ticket-kind">{{ ticketKind(option.product) }}</text>
            <view class="tier-bottom">
              <text class="ticket-price"><text class="price-symbol">¥</text><text class="price-val">{{ money(option.price) }}</text></text>
            </view>
          </button>
        </view>

        <view class="quantity-divider">
          <view class="quantity-info">
            <text class="compact-title">购买数量</text>
            <text class="quantity-caption">{{ chosen ? '最多可购 '+maxQuantity+' '+(chosen.product.unit||'张') : '请先选择门票区域' }}</text>
          </view>
          <view class="quantity-control">
            <button class="qty-btn" :disabled="busy||!chosen||quantity<=1" @tap="changeQuantity(-1)">−</button>
            <text class="qty-value">{{ quantity }}</text>
            <button class="qty-btn" :disabled="busy||!chosen||quantity>=maxQuantity" @tap="changeQuantity(1)">＋</button>
          </view>
        </view>
      </view>

      <view id="visitor-info" class="guest-card visitor-card">
        <view class="guest-heading">
          <text class="compact-title">取票人信息</text>
          <text class="guest-heading-hint">每单填写一位取票人</text>
        </view>
        <view class="guest-field" :class="{'field-invalid':fieldErrors.name}">
          <text class="guest-label">姓名</text>
          <input v-model="guest.name" placeholder="请输入真实姓名" placeholder-class="input-placeholder" maxlength="50" :disabled="busy" :focus="fieldFocus==='name'" @input="editGuest" @blur="blurGuest('name')" />
        </view>
        <text v-if="fieldErrors.name" class="field-error">{{ fieldErrors.name }}</text>
        <view class="guest-field" :class="{'field-invalid':fieldErrors.mobile}">
          <text class="guest-label">手机号</text>
          <input v-model="guest.mobile" type="number" placeholder="用于联系与现场取票" placeholder-class="input-placeholder" maxlength="11" :disabled="busy" :focus="fieldFocus==='mobile'" @input="editGuest" @blur="blurGuest('mobile')" />
        </view>
        <text v-if="fieldErrors.mobile" class="field-error">{{ fieldErrors.mobile }}</text>
        <view class="guest-field last-field" :class="{'field-invalid':fieldErrors.idCard}">
          <text class="guest-label">身份证号</text>
          <input v-model="guest.idCard" type="idcard" placeholder="18位身份证号，末位支持X" placeholder-class="input-placeholder" maxlength="18" :disabled="busy" :focus="fieldFocus==='idCard'" @input="editGuest" @blur="blurGuest('idCard')" />
        </view>
        <text v-if="fieldErrors.idCard" class="field-error">{{ fieldErrors.idCard }}</text>
        <text class="guest-note">用于本单实名信息登记、联系与现场取票核验，不默认保存为常用游客。</text>
      </view>

      <view class="notice-card compact-notice">
        <view class="block-heading notice-head" @tap="noticeOpen=!noticeOpen">
          <text class="heading-text">购票须知</text>
          <text class="block-hint notice-toggle">{{ noticeOpen?'收起':'查看详情 ›' }}</text>
        </view>
        <text class="notice-short">{{ chosen?.product.refundPolicy?.text || product.refundPolicy?.text || '退票请联系客服并提供订单号，客服核实后办理。' }}</text>
        <text v-if="noticeOpen" class="notice-body">{{ chosen?.product.description || product.description }}</text>
      </view>

      <view class="booking-bar unified-checkout">
        <view v-if="chosen" class="checkout-summary-bar">
          <text class="checkout-summary">已选：{{ [selectedDate, selectedTime, ticketName(chosen.product), quantity + (chosen.product.unit || '张')].filter(Boolean).join(' · ') }}</text>
        </view>
        <view class="checkout-row">
          <view class="checkout-total">
            <text class="total-caption">实付金额<text v-if="chosen"> · {{ quantity }}{{ chosen.product.unit||'张' }}</text></text>
            <text v-if="total==null" class="checkout-placeholder">请先选择票档</text>
            <text v-else class="checkout-price"><text class="checkout-symbol">¥</text>{{ money(total) }}</text>
          </view>
          <button class="reserve-button" :class="{ pending: !chosen }" :disabled="loading||busy" :loading="busy" @tap="reserve">{{ busy?'正在提交':'确认并付款' }}</button>
        </view>
      </view>

      <view v-if="calendarOpen" class="calendar-overlay" @tap="calendarOpen=false">
        <view class="calendar-sheet" @tap.stop>
          <view class="sheet-handle" />
          <view class="sheet-title">
            <text>选择游玩日期</text>
            <text class="sheet-close" @tap="calendarOpen=false">×</text>
          </view>
          <view class="month-control">
            <button class="month-btn" :disabled="loading || month <= today.slice(0,7)" @tap="turnMonth(-1)">‹</button>
            <text class="month-label">{{ month.replace('-', '年') }}月</text>
            <button class="month-btn" :disabled="loading || month >= lastMonth" @tap="turnMonth(1)">›</button>
          </view>
          <view v-if="loading" class="loading-note sheet-loading">正在加载价格日历…</view>
          <view v-else class="calendar-grid">
            <text v-for="w in ['日','一','二','三','四','五','六']" :key="w" class="weekday">{{ w }}</text>
            <button v-for="(cell,index) in calendarDays" :key="cell.date || 'blank'+index" class="calendar-day" :class="{active:!!cell.date && selectedDate===cell.date, blank:!cell.date}" :disabled="!cell.available" @tap="chooseDate(cell);calendarOpen=false">
              <text class="day-num">{{ cell.date ? Number(cell.date.slice(-2)) : '' }}</text>
              <text class="calendar-price">{{ cell.available ? '¥'+money(cell.price) : '' }}</text>
            </button>
          </view>
          <text class="calendar-caption">仅可选择有价格的可售日期</text>
        </view>
      </view>
    </template>
  </view>
</template>
<script setup>
import { ref, computed } from 'vue';
import TicketIcon from '@/ticket/TicketIcon.vue';
import { onLoad } from '@dcloudio/uni-app';
import { loadCatalog, loadCalendar, money, showError, hasLogin, ensureLogin, createOrder, payOrder } from '@/ticket/api';
import { relatedCatalogProducts } from '@/ticket/catalog';
import { productMapImages } from '@/ticket/product-maps';
import { guestErrors, normalizedGuest } from '@/ticket/guest';
import { openLogin } from '@/ticket/presentation';
const quantity=ref(1), guest=ref({name:'',mobile:'',idCard:''}), fieldErrors=ref({}), fieldFocus=ref(''), busy=ref(false);
const coverFailed=ref(false);
let requestKey='',requestBody='';
const product=ref(); const variants=ref([]); const slots=ref([]); const selectedDate=ref(''); const selectedTime=ref(''); const selectedProductId=ref(null);
const today=ref(''); const month=ref(''); const serverTime=ref(''); const loading=ref(false); const error=ref(''); const calendarError=ref('');
const calendarOpen=ref(false); const noticeOpen=ref(false); const simulatedPayment=ref(false); let entryId=''; let requestId=0;
const baseName=p=>String(p.name || '').split(' · ')[0];
const title=computed(()=>product.value ? baseName(product.value) : '');
const mapImages=computed(()=>productMapImages(product.value));
function previewTicketMap(key){
 const image=mapImages.value.find(item=>item.key===key);if(!image)return;
 uni.previewImage({urls:mapImages.value.map(item=>item.url),current:image.url,fail:()=>showError(new Error(image.label+'暂时无法打开，请稍后重试'))});
}
const lastMonth=computed(()=>today.value ? String(Number(today.value.slice(0,4))+1)+today.value.slice(4,7) : '');
const usable=s=>s.available>0 && s.saleEndAt>serverTime.value && s.performanceDate>=today.value;
const times=computed(()=>[...new Set(slots.value.filter(s=>s.performanceDate===selectedDate.value && usable(s)).map(s=>s.sessionTime))].sort());
const options=computed(()=>variants.value.flatMap(p=>{
 if(!p.scheduled) return Number(p.available)>0 ? [{product:p,available:Number(p.available),price:p.price,slot:null}] : [];
 const slot=slots.value.find(s=>s.productId===p.id && s.performanceDate===selectedDate.value && s.sessionTime===selectedTime.value && usable(s));
 return slot ? [{product:p,available:Number(slot.available),price:slot.price,slot}] : [];
}));
const chosen=computed(()=>options.value.find(o=>o.product.id===selectedProductId.value));
const calendarDays=computed(()=>{
 if(!month.value) return [];
 const [year,m]=month.value.split('-').map(Number); const offset=new Date(year,m-1,1).getDay();
 return [...Array.from({length:offset},()=>({date:'',available:false})),...Array.from({length:new Date(year,m,0).getDate()},(_,i)=>{
 const date=month.value+'-'+String(i+1).padStart(2,'0'); const rows=slots.value.filter(s=>s.performanceDate===date && usable(s));
 return {date,available:rows.length>0,price:rows.length ? Math.min(...rows.map(s=>s.price)) : null};
 })];
});
const quickDates=computed(()=>calendarDays.value.filter(c=>c.date>=today.value && c.available).slice(0,10));
function weekday(date){const d=new Date(date+'T12:00:00');return date===today.value?'今天':['周日','周一','周二','周三','周四','周五','周六'][d.getDay()];}
function ticketName(p){return p.areaName || ticketKind(p) || '通用区域';}
function ticketKind(p){return (p.sessionLabel || '').split(' / ').filter(part=>!/^\d{1,2}:\d{2}$/.test(part) && part!==p.areaName).join(' · ');}
const hasTicketTypes=computed(()=>new Set(options.value.map(o=>ticketKind(o.product)).filter(Boolean)).size>1);

let incomingSlot='',incomingMonth='';
onLoad(async ({id,scheduleId,month:requestedMonth})=>{entryId=id;incomingSlot=scheduleId||'';incomingMonth=requestedMonth||'';await load();});
async function load(){
 try{error.value='';const c=await loadCatalog();const found=c.products.find(p=>String(p.id)===String(entryId));if(!found)throw Error('门票已下架，请返回重新选票');
 product.value=found;simulatedPayment.value=Boolean(c.simulatedPayment);today.value=c.today;month.value=/^\d{4}-\d{2}$/.test(incomingMonth)?incomingMonth:c.today.slice(0,7);
 variants.value=relatedCatalogProducts(c.products, found);
 if(found.scheduled){await refresh();if(incomingSlot){const slot=slots.value.find(s=>String(s.id)===String(incomingSlot)&&s.productId===found.id&&usable(s));if(slot){selectedDate.value=slot.performanceDate;selectedTime.value=slot.sessionTime;selectedProductId.value=found.id;}else{selectedDate.value='';selectedTime.value='';selectedProductId.value=null;showError(new Error('原场次已不可订，请重新选择'));}}}else if(options.value.length===1)selectedProductId.value=found.id;
 }catch(e){error.value=e.message;}
}
async function refresh(){
 const key=++requestId;loading.value=true;calendarError.value='';slots.value=[];
 try{const results=await Promise.all(variants.value.filter(p=>p.scheduled).map(async p=>({id:p.id,result:await loadCalendar(p.id,month.value)})));
 if(key!==requestId)return; slots.value=results.flatMap(({id,result})=>result.rows.map(s=>({...s,productId:id})));if(results.length){today.value=results[0].result.today;serverTime.value=results[0].result.serverTime;}
 }catch(e){if(key===requestId)calendarError.value=e.message || '日历加载失败，请重试';}finally{if(key===requestId){loading.value=false;if(!calendarError.value && !selectedDate.value && quickDates.value.length)chooseDate(quickDates.value[0]);}}
}
function chooseDate(cell){if(busy.value || loading.value || !cell.available)return;quantity.value=1;selectedDate.value=cell.date;selectedTime.value='';selectedProductId.value=null;if(times.value.length)chooseTime(times.value[0]);}
function chooseTime(time){if(busy.value || loading.value || !times.value.includes(time))return;quantity.value=1;selectedTime.value=time;selectedProductId.value=options.value.length===1?options.value[0].product.id:null;}
async function turnMonth(delta){if(busy.value || loading.value)return;const [year,m]=month.value.split('-').map(Number);const date=new Date(year,m-1+delta,1);const next=date.getFullYear()+'-'+String(date.getMonth()+1).padStart(2,'0');if(next<today.value.slice(0,7)||next>lastMonth.value)return;month.value=next;selectedDate.value='';selectedTime.value='';selectedProductId.value=null;await refresh();}
const maxQuantity=computed(()=>chosen.value?Math.min(10,chosen.value.available):1);
const total=computed(()=>chosen.value?chosen.value.price*quantity.value:null);
function selectVariant(id){if(busy.value||loading.value)return;selectedProductId.value=id;quantity.value=1;}
function changeQuantity(delta){if(busy.value)return;const next=quantity.value+delta;if(next>=1&&next<=maxQuantity.value){quantity.value=next;}}
function editGuest(){fieldErrors.value={};}
function blurGuest(field){if(!guest.value[field]?.trim()){fieldFocus.value='';return;}if(field==='idCard')guest.value.idCard=guest.value.idCard.trim().toUpperCase();const errors=guestErrors(guest.value);fieldErrors.value={...fieldErrors.value,[field]:errors[field]||''};fieldFocus.value='';}
async function reserve(){
 if(busy.value||loading.value)return;
 if(!hasLogin()){openLogin();return;}
 if(!chosen.value){uni.pageScrollTo({selector:'#booking-options',duration:200});showError(new Error(!selectedDate.value&&product.value.scheduled?'请选择出行日期':!selectedTime.value&&product.value.scheduled?'请选择演出场次':'请选择票档'));return;}
 if(!Number.isInteger(quantity.value)||quantity.value<1||quantity.value>maxQuantity.value){showError(new Error('请核对购买数量'));return;}
 const errors=guestErrors(guest.value);fieldErrors.value=errors;
 if(Object.keys(errors).length){fieldFocus.value=Object.keys(errors)[0];uni.pageScrollTo({selector:'#visitor-info',duration:200});showError(new Error(errors[fieldFocus.value]));return;}
 const option=chosen.value;const visitor=normalizedGuest(guest.value);
 const data={productId:option.product.id,quantity:quantity.value,pickupType:'PHONE',pickupSuffix:visitor.mobile.slice(-6),guest:visitor};if(option.slot)data.scheduleId=option.slot.id;
 const body=JSON.stringify(data);if(body!==requestBody){requestKey=`qgq_${Date.now()}_${Math.random().toString(36).slice(2)}`;requestBody=body;}
 busy.value=true;let order;let paymentResult;
 try{await ensureLogin();order=await createOrder({...data,requestKey});if(order.amount!==option.price*quantity.value)throw new Error('价格已更新，请在订单中核对后再付款');if(option.product.refundPolicy?.text&&order.refundRuleText!==option.product.refundPolicy.text)throw new Error('退票规则已更新，请在订单中核对后再付款');if(order.status==='WAITING')paymentResult=await payOrder(order.id);}
 catch(e){showError(e);return;}finally{busy.value=false;}
 if(order)uni.redirectTo({url:'/pages/ticket/order?id='+encodeURIComponent(order.id)+(paymentResult?.pending?'&payment=pending':'')});
}
function goBack(){uni.navigateBack();}
</script>
<style scoped>
.detail-page {
  min-height: 100vh;
  box-sizing: border-box;
  padding: 20rpx 24rpx calc(210rpx + env(safe-area-inset-bottom));
  background: #F4F5F7;
  color: #1D2129;
  font-family: -apple-system, BlinkMacSystemFont, 'PingFang SC', 'Hiragino Sans GB', 'HarmonyOS Sans SC', 'Noto Sans SC', 'Helvetica Neue', sans-serif;
}

.simulation-strip {
  margin: -20rpx -24rpx 16rpx;
  padding: 12rpx 24rpx;
  background: #F8F7F4;
  text-align: center;
}

.sim-text {
  font-size: 21rpx;
  color: #8E867B;
  line-height: 1.4;
}

.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 24rpx;
  text-align: center;
  padding: 120rpx 36rpx;
}

.empty-text {
  color: #86909C;
  font-size: 26rpx;
  line-height: 1.7;
}

.retry-button {
  margin: 0;
  padding: 0 36rpx;
  height: 68rpx;
  line-height: 68rpx;
  border-radius: 34rpx;
  background: #FDF2F2;
  color: #B32424;
  font-size: 25rpx;
  font-weight: 500;
}

/* Compact 4:5 Poster Product Header */
.product-card {
  display: flex;
  align-items: center;
  gap: 24rpx;
  padding: 24rpx;
  background: #FFFFFF;
  border-radius: 22rpx;
  box-shadow: 0 2rpx 12rpx rgba(0, 0, 0, 0.025);
}

.product-image {
  width: 112rpx;
  height: 140rpx;
  flex-shrink: 0;
  border-radius: 16rpx;
  background: #ECEEF2;
  border: 1rpx solid rgba(0, 0, 0, 0.04);
}

.product-info {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 10rpx;
}

.product-title {
  display: block;
  font-size: 32rpx;
  font-weight: 600;
  color: #1D2129;
  line-height: 1.35;
}

.product-subtitle {
  display: block;
  font-size: 23rpx;
  color: #86909C;
  line-height: 1.45;
}

.product-meta {
  display: flex;
  align-items: center;
  gap: 14rpx;
  margin-top: 4rpx;
}

.meta-pill {
  display: inline-flex;
  align-items: center;
  gap: 8rpx;
  padding: 4rpx 14rpx;
  border-radius: 8rpx;
  background: #F4F5F7;
  color: #4E5969;
  font-size: 20rpx;
  line-height: 1.45;
}

.meta-dot {
  width: 8rpx;
  height: 8rpx;
  border-radius: 50%;
  background: #B32424;
}

.meta-note {
  font-size: 21rpx;
  color: #86909C;
}

/* Main Cards */
.selection-card,
.guest-card,
.notice-card {
  background: #FFFFFF;
  border-radius: 22rpx;
  padding: 28rpx 26rpx;
  margin-top: 20rpx;
  box-shadow: 0 2rpx 12rpx rgba(0, 0, 0, 0.025);
}

.block-heading {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 16rpx;
  margin-bottom: 18rpx;
}

.heading-text {
  font-size: 29rpx;
  font-weight: 600;
  color: #1D2129;
  line-height: 1.4;
}

.block-hint {
  font-size: 22rpx;
  color: #86909C;
  text-align: right;
  line-height: 1.4;
}

.tabular {
  font-variant-numeric: tabular-nums;
}

.session-heading,
.ticket-heading {
  margin-top: 32rpx;
}

.ticket-heading.first-block {
  margin-top: 0;
}

/* Date Strip with Soft Right Fade Mask */
.date-picker-row {
  display: flex;
  gap: 12rpx;
  align-items: stretch;
}

.date-strip-wrap {
  position: relative;
  flex: 1;
  min-width: 0;
  width: 0;
}

.date-strip {
  width: 100%;
  white-space: nowrap;
}

.date-strip-inner {
  display: flex;
  gap: 12rpx;
  padding-right: 28rpx;
}

.few-dates .date-strip-inner {
  width: 100%;
  box-sizing: border-box;
  padding-right: 0;
}

.few-dates .date-option {
  flex: 1;
  min-width: 0;
  width: auto;
}

.few-dates .date-fade {
  display: none;
}

.date-fade {
  position: absolute;
  top: 0;
  right: 0;
  bottom: 0;
  width: 36rpx;
  background: linear-gradient(90deg, rgba(255, 255, 255, 0) 0%, rgba(255, 255, 255, 0.96) 100%);
  pointer-events: none;
}

.date-option {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  width: 156rpx;
  box-sizing: border-box;
  min-height: 128rpx;
  padding: 16rpx 10rpx;
  margin: 0;
  background: #F7F8FA;
  border: 2rpx solid transparent;
  border-radius: 16rpx;
  line-height: 1.3;
  color: #1D2129;
}

.date-week {
  font-size: 21rpx;
  color: #86909C;
}

.date-number {
  font-size: 28rpx;
  font-weight: 600;
  color: #1D2129;
  margin: 6rpx 0 4rpx;
  font-variant-numeric: tabular-nums;
}

.date-price {
  font-size: 19rpx;
  color: #4E5969;
  font-variant-numeric: tabular-nums;
}

.calendar-entry {
  flex: 0 0 92rpx;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 2rpx;
  margin: 0;
  padding: 10rpx 0;
  background: #F7F8FA;
  border: 1rpx solid #EFEFF2;
  border-radius: 16rpx;
  line-height: 1.25;
  color: #4E5969;
}

.calendar-entry-label {
  font-size: 22rpx;
}

.calendar-entry-arrow {
  font-size: 24rpx;
  color: #86909C;
  margin-top: 2rpx;
}

/* Session Grid (Adaptive 2 or 3 columns) */
.session-list {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 14rpx;
}

.session-list.two-sessions {
  grid-template-columns: repeat(2, minmax(0, 1fr));
}

.session-option {
  margin: 0;
  width: 100%;
  height: 80rpx;
  line-height: 80rpx;
  padding: 0 12rpx;
  box-sizing: border-box;
  border: 2rpx solid transparent;
  border-radius: 16rpx;
  background: #F7F8FA;
  color: #1D2129;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6rpx;
}

.session-time {
  font-size: 28rpx;
  font-weight: 500;
  font-variant-numeric: tabular-nums;
}

.session-unit {
  font-size: 22rpx;
  color: #86909C;
}

/* 2x2 Seat Tier Grid */
.ticket-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16rpx;
}

.ticket-grid.single-tier {
  grid-template-columns: 1fr;
}

.ticket-option {
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  width: 100%;
  min-height: 158rpx;
  margin: 0;
  padding: 24rpx 24rpx 22rpx;
  box-sizing: border-box;
  text-align: left;
  border: 2rpx solid transparent;
  border-radius: 18rpx;
  background: #F7F8FA;
  line-height: 1.35;
}

.tier-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8rpx;
  width: 100%;
}

.ticket-name {
  font-size: 28rpx;
  font-weight: 500;
  color: #1D2129;
  overflow-wrap: anywhere;
}

.tier-check {
  width: 32rpx;
  height: 32rpx;
  line-height: 32rpx;
  text-align: center;
  border-radius: 50%;
  background: #B32424;
  color: #FFFFFF;
  font-size: 20rpx;
  font-weight: 700;
  flex-shrink: 0;
}

.ticket-stock {
  padding: 2rpx 10rpx;
  border-radius: 6rpx;
  background: #FDF2F2;
  color: #B32424;
  font-size: 19rpx;
  flex-shrink: 0;
}

.ticket-kind {
  display: block;
  margin-top: 6rpx;
  font-size: 21rpx;
  color: #86909C;
}

.tier-bottom {
  margin-top: 20rpx;
  display: flex;
  align-items: baseline;
}

.ticket-price {
  color: #1D2129;
  font-variant-numeric: tabular-nums;
}

.price-symbol {
  font-size: 22rpx;
  margin-right: 2rpx;
}

.price-val {
  font-size: 35rpx;
  font-weight: 600;
}

/* Active Selection State (Soft & Comfortable) */
.date-option.active,
.session-option.active,
.ticket-option.active {
  border-color: rgba(179, 36, 36, 0.55);
  background: #FFF6F6;
  color: #B32424;
}

.date-option.active .date-week,
.date-option.active .date-number,
.date-option.active .date-price,
.session-option.active .session-time,
.session-option.active .session-unit,
.ticket-option.active .ticket-name,
.ticket-option.active .ticket-price {
  color: #B32424;
}

.section-placeholder,
.loading-note {
  font-size: 24rpx;
  color: #86909C;
  line-height: 1.6;
  padding: 8rpx 4rpx 4rpx;
}

.inline-error {
  font-size: 22rpx;
  line-height: 1.6;
  color: #B32424;
  margin-top: 14rpx;
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.inline-retry {
  font-weight: 500;
}

/* Unified Quantity Row inside Main Decision Card */
.quantity-divider {
  margin-top: 30rpx;
  padding-top: 26rpx;
  border-top: 1rpx solid #F0F1F5;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20rpx;
}

.quantity-info {
  flex: 1;
  min-width: 0;
}

.compact-title {
  font-size: 29rpx;
  font-weight: 600;
  color: #1D2129;
}

.quantity-caption {
  display: block;
  font-size: 22rpx;
  color: #86909C;
  margin-top: 4rpx;
}

.quantity-control {
  display: flex;
  align-items: center;
  gap: 8rpx;
  padding: 6rpx;
  background: #F4F5F7;
  border-radius: 999rpx;
}

.qty-btn {
  width: 54rpx;
  height: 54rpx;
  line-height: 54rpx;
  padding: 0;
  margin: 0;
  border-radius: 50%;
  background: #FFFFFF;
  color: #1D2129;
  font-size: 28rpx;
  box-shadow: 0 2rpx 4rpx rgba(0, 0, 0, 0.05);
}

.qty-btn[disabled] {
  color: #C9CDD4;
  background: transparent;
  box-shadow: none;
}

.qty-value {
  min-width: 48rpx;
  text-align: center;
  font-size: 28rpx;
  font-weight: 600;
  color: #1D2129;
  font-variant-numeric: tabular-nums;
}

/* Visitor Form */
.guest-heading {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12rpx;
  margin-bottom: 10rpx;
}

.guest-heading-hint {
  font-size: 22rpx;
  color: #86909C;
}

.guest-field {
  display: flex;
  align-items: center;
  gap: 20rpx;
  min-height: 92rpx;
  border-bottom: 1rpx solid #F0F1F5;
}

.guest-field.last-field {
  border-bottom: 0;
}

.guest-label {
  width: 128rpx;
  flex-shrink: 0;
  font-size: 26rpx;
  color: #4E5969;
}

.guest-field input {
  flex: 1;
  min-width: 0;
  font-size: 26rpx;
  color: #1D2129;
  height: 72rpx;
}

.input-placeholder {
  color: #C9CDD4;
}

.field-invalid {
  border-bottom-color: #B32424;
}

.field-error {
  display: block;
  font-size: 22rpx;
  color: #B32424;
  line-height: 1.5;
  padding: 8rpx 0 4rpx 148rpx;
}

.guest-note {
  display: block;
  margin-top: 14rpx;
  font-size: 21rpx;
  color: #86909C;
  line-height: 1.6;
}

/* Notice & Agreement */
.notice-head {
  margin-bottom: 12rpx;
}

.notice-toggle {
  color: #86909C;
}

.notice-short {
  display: block;
  font-size: 24rpx;
  color: #4E5969;
  line-height: 1.65;
}

.notice-body {
  display: block;
  margin-top: 18rpx;
  padding-top: 18rpx;
  border-top: 1rpx solid #F0F1F5;
  font-size: 24rpx;
  color: #4E5969;
  line-height: 1.8;
  white-space: pre-wrap;
}

/* Sticky Checkout Bar */
.booking-bar {
  position: fixed;
  left: 0;
  right: 0;
  bottom: 0;
  z-index: 20;
  box-sizing: border-box;
  background: #FFFFFF;
  border-top: 1rpx solid #F0F1F5;
  box-shadow: 0 -4rpx 18rpx rgba(0, 0, 0, 0.035);
  padding: 18rpx 28rpx calc(18rpx + env(safe-area-inset-bottom));
}

.checkout-summary-bar {
  margin-bottom: 12rpx;
  padding: 8rpx 16rpx;
  background: #F4F5F7;
  border-radius: 10rpx;
}

.checkout-summary {
  display: block;
  color: #4E5969;
  font-size: 22rpx;
  line-height: 1.4;
}

.checkout-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 24rpx;
}

.checkout-total {
  min-width: 0;
  flex: 1;
}

.total-caption {
  display: block;
  font-size: 21rpx;
  color: #86909C;
  line-height: 1.4;
}

.checkout-placeholder {
  display: block;
  font-size: 28rpx;
  font-weight: 500;
  color: #86909C;
  line-height: 1.4;
  margin-top: 2rpx;
}

.checkout-price {
  display: block;
  font-size: 40rpx;
  line-height: 1.2;
  color: #B32424;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
  margin-top: 2rpx;
}

.checkout-symbol {
  font-size: 24rpx;
  margin-right: 4rpx;
}

.reserve-button {
  flex: 0 0 284rpx;
  height: 84rpx;
  line-height: 84rpx;
  margin: 0;
  padding: 0 24rpx;
  border-radius: 42rpx;
  background: #B32424;
  color: #FFFFFF;
  font-size: 28rpx;
  font-weight: 500;
  white-space: nowrap;
}

.reserve-button.pending {
  opacity: 0.52;
}

.reserve-button:active {
  background: #961D1D;
}

.reserve-button[disabled] {
  opacity: 0.45;
}

/* Calendar Bottom Sheet */
.calendar-overlay {
  position: fixed;
  inset: 0;
  background: rgba(0, 0, 0, 0.45);
  z-index: 50;
  display: flex;
  align-items: flex-end;
}

.calendar-sheet {
  width: 100%;
  background: #FFFFFF;
  border-radius: 28rpx 28rpx 0 0;
  padding: 18rpx 28rpx calc(32rpx + env(safe-area-inset-bottom));
  box-sizing: border-box;
  max-height: 84vh;
  max-height: 84dvh;
  overflow-y: auto;
  overscroll-behavior: contain;
}

.sheet-handle {
  width: 68rpx;
  height: 8rpx;
  background: #E5E6EB;
  border-radius: 999rpx;
  margin: 0 auto 24rpx;
}

.sheet-title {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 32rpx;
  font-weight: 600;
  color: #1D2129;
  padding: 0 4rpx;
}

.sheet-close {
  font-size: 40rpx;
  font-weight: 400;
  color: #86909C;
  padding: 0 10rpx;
  line-height: 1;
}

.month-control {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin: 26rpx 0 20rpx;
}

.month-label {
  font-size: 30rpx;
  font-weight: 600;
  color: #1D2129;
  font-variant-numeric: tabular-nums;
}

.month-btn {
  margin: 0;
  padding: 0;
  width: 60rpx;
  height: 60rpx;
  line-height: 56rpx;
  border-radius: 50%;
  background: #F4F5F7;
  color: #1D2129;
  font-size: 36rpx;
}

.month-btn[disabled] {
  opacity: 0.3;
}

.sheet-loading {
  text-align: center;
  padding: 60rpx 0;
}

.calendar-grid {
  display: grid;
  grid-template-columns: repeat(7, minmax(0, 1fr));
  gap: 10rpx;
}

.weekday {
  text-align: center;
  font-size: 22rpx;
  color: #86909C;
  padding: 8rpx 0 14rpx;
}

.calendar-day {
  min-width: 0;
  width: 100%;
  margin: 0;
  padding: 12rpx 0;
  min-height: 94rpx;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 4rpx;
  background: #F7F8FA;
  border: 2rpx solid transparent;
  border-radius: 14rpx;
  line-height: 1.3;
  color: #1D2129;
}

.day-num {
  font-size: 28rpx;
  font-weight: 500;
  font-variant-numeric: tabular-nums;
}

.calendar-day[disabled] {
  background: transparent;
  color: #C9CDD4;
}

.calendar-price {
  font-size: 18rpx;
  color: #B32424;
  font-variant-numeric: tabular-nums;
}

.calendar-day.active {
  background: #B32424;
  border-color: #B32424;
  color: #FFFFFF;
}

.calendar-day.active .day-num,
.calendar-day.active .calendar-price {
  color: #FFFFFF;
}

.calendar-day.blank {
  visibility: hidden;
}

.calendar-caption {
  display: block;
  font-size: 22rpx;
  color: #86909C;
  text-align: center;
  margin-top: 24rpx;
}
.ticket-map-actions { display:flex;gap:16rpx;margin:0 0 20rpx; }
.ticket-map-button { display:flex;align-items:center;gap:12rpx;flex:1;min-width:0;margin:0;padding:0 22rpx;height:76rpx;border:1rpx solid #EACDCA;border-radius:14rpx;background:#FCF2F0;color:#A53D36;line-height:1.4; }
.ticket-map-button::after { border:0; }
.map-button-label { font-size:26rpx;font-weight:600; }
.map-button-arrow { margin-left:auto;font-size:32rpx;line-height:1; }
</style>
