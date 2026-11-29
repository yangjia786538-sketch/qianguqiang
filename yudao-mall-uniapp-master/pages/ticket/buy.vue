<template>
  <view class="detail-page">
    <view v-if="error" class="empty-state"><text>{{ error }}</text><button @tap="load">重新加载</button></view>
    <view v-else-if="!product" class="empty-state">正在加载门票…</view>
    <template v-else>
      <view class="product-card"><image class="product-image" :src="coverFailed || !product.coverUrl ? '/static/ticket/art/changan-hero-v1.jpg' : product.coverUrl" mode="aspectFill" @error="coverFailed=true" />
        
        
        <view class="product-info"><text class="product-title">{{ title }}</text><text class="product-subtitle">{{ product.experience || '演出门票 · 现场领取纸质票' }}</text></view>
      </view>
      <view v-if="simulatedPayment" class="simulation-strip">测试环境 · 模拟支付，不会真实扣款</view>
      <view id="booking-options" class="selection-card" :class="{ 'pending-selection': product.scheduled && !selectedDate }">
        <template v-if="product.scheduled">
          <view class="block-heading"><text>选择日期</text><text class="block-hint">{{ selectedDate || '请选择出行日期' }}</text></view>
          <view class="date-picker-row" :class="{ 'few-dates': quickDates.length <= 3 }"><scroll-view class="date-strip" scroll-x><view class="date-strip-inner"><button v-for="cell in quickDates" :key="cell.date" class="date-option" :class="{active:selectedDate===cell.date}" :disabled="!cell.available || loading || busy" @tap="chooseDate(cell)"><text class="date-week">{{ weekday(cell.date) }}</text><text class="date-number">{{ cell.date.slice(5) }}</text><text class="date-price">{{ cell.available ? '¥'+money(cell.price)+'起' : '未开售' }}</text></button></view></scroll-view><button class="calendar-entry" @tap="calendarOpen=true"><text>更多日期</text><text>›</text></button></view>
          <view v-if="calendarError" class="inline-error"><text>{{ calendarError }}</text><text @tap="refresh">重新加载</text></view>
          <view v-if="loading" class="loading-note">正在读取场次与价格…</view>
          <view class="block-heading session-heading"><text>选择场次</text><text class="block-hint">演出开始时间</text></view>
          <view v-if="!selectedDate" class="section-placeholder">请先选择出行日期</view>
          <view v-else-if="!times.length" class="section-placeholder">该日期暂无可售场次，请更换日期</view>
          <view v-else class="session-list"><button v-for="time in times" :key="time" class="session-option" :class="{active:selectedTime===time}" @tap="chooseTime(time)">{{ time }}</button></view>
        </template>
        <view class="block-heading ticket-heading"><text>选择票档</text><text class="block-hint">{{ product.scheduled && !selectedTime ? '请选择座位区域' : options.length+'个区域可订' }}</text></view>
        <view v-if="product.scheduled && !selectedTime" class="section-placeholder">选择日期、场次后查看区域价格</view>
        <view v-else-if="!options.length" class="section-placeholder">当前场次暂无可售区域</view>
        <view v-else class="ticket-grid"><button v-for="option in options" :key="option.product.id" class="ticket-option" :class="{active:selectedProductId===option.product.id}" @tap="selectVariant(option.product.id)"><text class="ticket-name">{{ ticketName(option.product) }}</text><text v-if="hasTicketTypes" class="ticket-kind">{{ ticketKind(option.product) }}</text><text v-if="option.available <= 5" class="ticket-stock">剩余 {{ option.available }} {{ option.product.unit || '张' }}</text><text class="ticket-price">¥<text>{{ money(option.price) }}</text></text><text class="selection-radio" :class="{checked:selectedProductId===option.product.id}">{{ selectedProductId===option.product.id ? '✓' : '' }}</text></button></view>
      </view>
      <view class="guest-card quantity-card"><view><text class="compact-title">购买数量</text><text class="quantity-caption">{{ chosen ? '最多可购 '+maxQuantity+' '+(chosen.product.unit||'张') : '请先选择门票区域' }}</text></view><view class="quantity-control"><button :disabled="busy||!chosen||quantity<=1" @tap="changeQuantity(-1)">−</button><text>{{ quantity }}</text><button :disabled="busy||!chosen||quantity>=maxQuantity" @tap="changeQuantity(1)">＋</button></view></view>
      <view id="visitor-info" class="guest-card"><view class="guest-heading"><text class="compact-title">取票人信息</text><text>每单填写一位取票人</text></view>
        <view class="guest-field" :class="{'field-invalid':fieldErrors.name}"><text class="guest-label">取票人</text><input v-model="guest.name" placeholder="请输入真实姓名" maxlength="50" :disabled="busy" :focus="fieldFocus==='name'" @input="editGuest" @blur="blurGuest('name')" /></view><text v-if="fieldErrors.name" class="field-error">{{ fieldErrors.name }}</text>
        <view class="guest-field" :class="{'field-invalid':fieldErrors.mobile}"><text class="guest-label">手机号</text><input v-model="guest.mobile" type="number" placeholder="用于订单联系与取票" maxlength="11" :disabled="busy" :focus="fieldFocus==='mobile'" @input="editGuest" @blur="blurGuest('mobile')" /></view><text v-if="fieldErrors.mobile" class="field-error">{{ fieldErrors.mobile }}</text>
        <view class="guest-field" :class="{'field-invalid':fieldErrors.idCard}"><text class="guest-label">身份证号</text><input v-model="guest.idCard" type="idcard" placeholder="18位身份证号，末位支持X" maxlength="18" :disabled="busy" :focus="fieldFocus==='idCard'" @input="editGuest" @blur="blurGuest('idCard')" /></view><text v-if="fieldErrors.idCard" class="field-error">{{ fieldErrors.idCard }}</text>
        <text class="guest-note">用于本单实名信息登记、联系与现场取票核验，不默认保存为常用游客。</text>
      </view>
      <view class="notice-card compact-notice"><view class="block-heading" @tap="noticeOpen=!noticeOpen"><text>购票与退票规则</text><text class="block-hint">{{ noticeOpen?'收起 ⌃':'查看 ›' }}</text></view><text class="notice-short">{{ chosen?.product.refundPolicy?.text || product.refundPolicy?.text || '此门票不支持自助退款，请联系客服' }}</text><text v-if="noticeOpen" class="notice-body">{{ chosen?.product.description || product.description }}</text></view>
      <view id="booking-agreement" class="booking-agreement"><view class="agreement-check" @tap="toggleAgreement"><checkbox :checked="agreed" color="#7c2827" :disabled="busy" /><text>我已阅读并同意</text></view><text class="agreement-link" @tap="noticeOpen=true">购票及退票规则</text><text>与</text><text class="agreement-link" @tap="openGuide('privacy')">游客信息处理说明</text></view>
      <view class="booking-bar unified-checkout"><text v-if="chosen" class="checkout-summary">{{ [selectedDate, selectedTime, ticketName(chosen.product), quantity + (chosen.product.unit || '张')].filter(Boolean).join(' · ') }}</text><view class="checkout-total"><text class="total-caption">实付金额<text v-if="chosen"> · {{ quantity }}{{ chosen.product.unit||'张' }}</text></text><text class="checkout-price">{{ total==null?'请选择门票':'¥'+money(total) }}</text></view><button class="reserve-button" :disabled="loading||busy" :loading="busy" @tap="reserve">{{ busy?'正在提交':'确认并付款' }}</button></view>
      <view v-if="calendarOpen" class="calendar-overlay" @tap="calendarOpen=false"><view class="calendar-sheet" @tap.stop><view class="sheet-handle"/><view class="sheet-title"><text>选择游玩日期</text><text class="sheet-close" @tap="calendarOpen=false">×</text></view><view class="month-control"><button :disabled="loading || month <= today.slice(0,7)" @tap="turnMonth(-1)">‹</button><text>{{ month.replace('-', '年') }}月</text><button :disabled="loading || month >= lastMonth" @tap="turnMonth(1)">›</button></view><view v-if="loading" class="loading-note">正在加载价格日历…</view><view v-else class="calendar-grid"><text v-for="w in ['日','一','二','三','四','五','六']" :key="w" class="weekday">{{ w }}</text><button v-for="(cell,index) in calendarDays" :key="cell.date || 'blank'+index" class="calendar-day" :class="{active:!!cell.date && selectedDate===cell.date, blank:!cell.date}" :disabled="!cell.available" @tap="chooseDate(cell);calendarOpen=false"><text>{{ cell.date ? Number(cell.date.slice(-2)) : '' }}</text><text class="calendar-price">{{ cell.available ? '¥'+money(cell.price) : '' }}</text></button></view><text class="calendar-caption">仅可选择有价格的可售日期</text></view></view>
    </template>
  </view>
</template>
<script setup>
import { ref, computed } from 'vue';
import TicketIcon from '@/ticket/TicketIcon.vue';
import { onLoad } from '@dcloudio/uni-app';
import { loadCatalog, loadCalendar, money, showError, hasLogin, ensureLogin, createOrder, payOrder } from '@/ticket/api';
import { relatedCatalogProducts } from '@/ticket/catalog';
import { guestErrors, normalizedGuest } from '@/ticket/guest';
import { openLogin, openGuide, openSupport } from '@/ticket/presentation';
const quantity=ref(1), guest=ref({name:'',mobile:'',idCard:''}), fieldErrors=ref({}), fieldFocus=ref(''), agreed=ref(false),busy=ref(false);
const coverFailed=ref(false);
let requestKey='',requestBody='';
const product=ref(); const variants=ref([]); const slots=ref([]); const selectedDate=ref(''); const selectedTime=ref(''); const selectedProductId=ref(null);
const today=ref(''); const month=ref(''); const serverTime=ref(''); const loading=ref(false); const error=ref(''); const calendarError=ref('');
const calendarOpen=ref(false); const noticeOpen=ref(false); const simulatedPayment=ref(false); let entryId=''; let requestId=0;
const baseName=p=>String(p.name || '').split(' · ')[0];
const title=computed(()=>product.value ? baseName(product.value) : '');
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
function chooseDate(cell){if(busy.value || loading.value || !cell.available)return;quantity.value=1;agreed.value=false;selectedDate.value=cell.date;selectedTime.value='';selectedProductId.value=null;if(times.value.length)chooseTime(times.value[0]);}
function chooseTime(time){if(busy.value || loading.value || !times.value.includes(time))return;quantity.value=1;agreed.value=false;selectedTime.value=time;selectedProductId.value=options.value.length===1?options.value[0].product.id:null;}
async function turnMonth(delta){if(busy.value || loading.value)return;const [year,m]=month.value.split('-').map(Number);const date=new Date(year,m-1+delta,1);const next=date.getFullYear()+'-'+String(date.getMonth()+1).padStart(2,'0');if(next<today.value.slice(0,7)||next>lastMonth.value)return;month.value=next;selectedDate.value='';selectedTime.value='';selectedProductId.value=null;await refresh();}
const maxQuantity=computed(()=>chosen.value?Math.min(10,chosen.value.available):1);
const total=computed(()=>chosen.value?chosen.value.price*quantity.value:null);
function selectVariant(id){if(busy.value||loading.value)return;selectedProductId.value=id;quantity.value=1;agreed.value=false;}
function changeQuantity(delta){if(busy.value)return;const next=quantity.value+delta;if(next>=1&&next<=maxQuantity.value){quantity.value=next;agreed.value=false;}}
function editGuest(){agreed.value=false;fieldErrors.value={};}
function blurGuest(field){if(!guest.value[field]?.trim()){fieldFocus.value='';return;}if(field==='idCard')guest.value.idCard=guest.value.idCard.trim().toUpperCase();const errors=guestErrors(guest.value);fieldErrors.value={...fieldErrors.value,[field]:errors[field]||''};fieldFocus.value='';}
function toggleAgreement(){if(!busy.value)agreed.value=!agreed.value;}
async function reserve(){
 if(busy.value||loading.value)return;
 if(!hasLogin()){openLogin();return;}
 if(!chosen.value){uni.pageScrollTo({selector:'#booking-options',duration:200});showError(new Error(!selectedDate.value&&product.value.scheduled?'请选择出行日期':!selectedTime.value&&product.value.scheduled?'请选择演出场次':'请选择票档'));return;}
 if(!Number.isInteger(quantity.value)||quantity.value<1||quantity.value>maxQuantity.value){showError(new Error('请核对购买数量'));return;}
 const errors=guestErrors(guest.value);fieldErrors.value=errors;
 if(Object.keys(errors).length){fieldFocus.value=Object.keys(errors)[0];uni.pageScrollTo({selector:'#visitor-info',duration:200});showError(new Error(errors[fieldFocus.value]));return;}
 if(!agreed.value){uni.pageScrollTo({selector:'#booking-agreement',duration:200});showError(new Error('请阅读并同意购票规则及游客信息处理说明'));return;}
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
.detail-page{min-height:100vh;box-sizing:border-box;padding:22rpx 20rpx calc(164rpx + env(safe-area-inset-bottom));background:#f7f5f4;color:#241d17;font-family:-apple-system,BlinkMacSystemFont,'PingFang SC','Microsoft YaHei',sans-serif}
.product-card{display:flex;gap:22rpx;padding:24rpx;background:#fff;border-radius:24rpx;align-items:center}.product-image{width:166rpx;height:174rpx;flex-shrink:0;border-radius:16rpx}.image-fallback{display:flex;flex-direction:column;justify-content:center;align-items:center;gap:12rpx;background:linear-gradient(145deg,#9c332c,#4b2521);color:#f5dfad}.image-fallback text:first-child{font-size:33rpx;letter-spacing:5rpx;font-family:serif}.image-fallback text:last-child{font-size:19rpx;letter-spacing:4rpx;color:#cba773}.product-info{flex:1;min-width:0}.product-title{font-size:31rpx;font-weight:650;line-height:1.45;display:block}.product-subtitle{font-size:23rpx;color:#9b948d;line-height:1.6;display:block;margin:12rpx 0}.product-badges{display:flex;flex-wrap:wrap;gap:8rpx}.product-badges text{padding:6rpx 10rpx;border-radius:6rpx;background:#fff7eb;border:1rpx solid #f5e8d3;color:#b28243;font-size:19rpx;line-height:1.4}.product-badges text:first-child{background:#f9f7f6;border-color:#f3f0ee;color:#a09790}.simulation-strip{font-size:20rpx;color:#b18751;line-height:1.6;padding:14rpx 12rpx 0}.selection-card{background:white;border-radius:24rpx;padding:30rpx 24rpx;margin-top:20rpx}.block-heading{display:flex;align-items:center;justify-content:space-between;gap:16rpx;margin-bottom:24rpx}.block-heading>text:first-child{font-size:32rpx;font-weight:650;line-height:1.5}.block-hint{font-size:22rpx;color:#aca6a1;font-weight:400;text-align:right;line-height:1.5}.date-picker-row{display:flex;gap:12rpx;align-items:stretch}.date-strip{flex:1;min-width:0;width:0;white-space:nowrap}.date-strip-inner{display:flex;gap:12rpx;padding-bottom:3rpx}.date-option{display:flex;flex-direction:column;align-items:center;justify-content:center;flex-shrink:0;width:142rpx;box-sizing:border-box;min-height:146rpx;padding:16rpx 8rpx;margin:0;background:#fbf9f8;border:1rpx solid #f2efec;border-radius:16rpx;line-height:1.5;color:#453d36}.date-week{font-size:23rpx;color:#99918a}.date-number{font-size:29rpx;font-weight:600;margin:4rpx 0}.date-price{font-size:22rpx;color:#8b302c}.calendar-entry{flex:0 0 98rpx;display:flex;flex-direction:column;align-items:center;justify-content:center;background:#fffaf3;border:1rpx solid #efce9f;border-radius:16rpx;line-height:1.6;margin:0;padding:0;box-shadow:0 6rpx 20rpx #cd953912}.calendar-entry text:first-child{font-size:28rpx;font-weight:600}.calendar-entry text:last-child{font-size:22rpx;color:#ca9247}.session-heading{margin-top:38rpx}.session-list{display:flex;flex-wrap:wrap;gap:14rpx}.session-option{margin:0;width:calc((100% - 28rpx)/3);box-sizing:border-box;line-height:74rpx;padding:0 10rpx;border:1rpx solid #f2efec;border-radius:12rpx;background:#fbf9f8;color:#534a43;font-size:29rpx}.ticket-heading{margin-top:38rpx}.ticket-grid{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:16rpx}.ticket-option{position:relative;margin:0;min-width:0;padding:22rpx 20rpx;text-align:left;border:1rpx solid #f2efec;border-radius:16rpx;background:#fbf9f8;line-height:1.5;display:flex;flex-direction:column;min-height:208rpx;box-sizing:border-box}.ticket-name{display:block;font-size:29rpx;font-weight:600;color:#312820;word-break:break-all}.ticket-stock{font-size:22rpx;color:#afa9a3;margin:8rpx 0 24rpx;display:block}.ticket-price{margin-top:auto;font-size:24rpx;color:#8b302c;display:block}.ticket-price text{font-size:36rpx;font-weight:650}.selected-tick{position:absolute;bottom:0;right:0;background:#df9636;color:white;border-radius:12rpx 0 14rpx 0;padding:2rpx 10rpx;font-size:20rpx}.active{border-color:#d99539!important;background:#fff7ec!important;color:#cc8b32!important}.active .date-week,.active .date-number,.active .ticket-stock{color:#cc8b32}.notice-card{margin-top:20rpx;padding:26rpx 24rpx;background:white;border-radius:24rpx}.notice-card .block-heading{margin-bottom:10rpx}.notice-card .block-heading>text:first-child{font-size:29rpx}.notice-short{display:block;font-size:23rpx;color:#a19891;line-height:1.7}.notice-body{display:block;margin-top:20rpx;padding-top:20rpx;border-top:1rpx solid #f4f2f0;font-size:24rpx;color:#80756c;line-height:1.8;white-space:pre-wrap}.booking-bar{position:fixed;left:0;right:0;bottom:0;z-index:20;display:flex;align-items:center;gap:24rpx;box-sizing:border-box;padding:20rpx 26rpx calc(20rpx + env(safe-area-inset-bottom));border-top:1rpx solid #f3f0ee;background:white}.bar-tools{display:flex;flex:1;justify-content:space-between;align-items:center}.bar-tools>view{display:flex;flex-direction:column;align-items:center;gap:4rpx;color:#a29a93;font-size:20rpx;min-width:64rpx}.tool-icon{font-size:38rpx;line-height:44rpx;color:#756a60}.reserve-button{flex:0 0 320rpx;margin:0;line-height:88rpx;border-radius:48rpx;background:linear-gradient(110deg,#a94a37,#8b302c);color:white;font-size:33rpx;font-weight:600;box-shadow:0 9rpx 26rpx #ff8b2526}.reserve-button[disabled]{opacity:.5}.section-placeholder,.loading-note{font-size:24rpx;color:#b3aba4;line-height:1.8;padding:10rpx 0 20rpx}.inline-error{font-size:22rpx;line-height:1.8;color:#c5753c;margin-top:16rpx;display:flex;justify-content:space-between}.empty-state{text-align:center;padding:80rpx 25rpx;color:#a69c94;font-size:26rpx;line-height:1.8}.empty-state button{margin-top:22rpx;font-size:25rpx}.calendar-overlay{position:fixed;inset:0;background:#0007;z-index:50;display:flex;align-items:flex-end}.calendar-sheet{width:100%;background:#fff;border-radius:30rpx 30rpx 0 0;padding:18rpx 24rpx calc(28rpx + env(safe-area-inset-bottom));box-sizing:border-box;max-height:85vh;overflow-y:auto}.sheet-handle{width:64rpx;height:7rpx;background:#e9e7e6;border-radius:10rpx;margin:0 auto 24rpx}.sheet-title{display:flex;align-items:center;justify-content:space-between;font-size:29rpx;font-weight:600;padding:0 6rpx}.sheet-close{font-size:38rpx;color:#afa8a1;padding:0 10rpx}.month-control{display:flex;justify-content:space-between;align-items:center;margin:26rpx 0 22rpx;font-size:32rpx;font-weight:600}.month-control button{margin:0;padding:0;width:60rpx;line-height:64rpx;background:transparent;font-size:42rpx}.month-control button[disabled]{opacity:.2}.calendar-grid{display:grid;grid-template-columns:repeat(7,minmax(0,1fr));gap:9rpx}.weekday{text-align:center;font-size:23rpx;color:#aca49d;padding:12rpx 0 20rpx}.calendar-day{min-width:0;width:100%;margin:0;padding:12rpx 0;min-height:94rpx;display:flex;flex-direction:column;align-items:center;justify-content:center;gap:5rpx;background:#fcfbfa;border:1rpx solid #f3f0ed;border-radius:12rpx;line-height:1.4;font-size:28rpx;color:#352c25}.calendar-day[disabled]{color:#dad5d1;border-color:transparent}.calendar-price{font-size:18rpx;color:#ef7163}.calendar-day.blank{visibility:hidden}.calendar-caption{display:block;font-size:21rpx;color:#b0a9a2;text-align:center;margin-top:24rpx}
/* Product selection is a utility screen: keep type and touch targets readable on phones. */
.detail-page.detail-page{padding:20rpx 20rpx calc(132rpx + env(safe-area-inset-bottom));font-family:-apple-system,BlinkMacSystemFont,'PingFang SC','Microsoft YaHei',sans-serif}
.detail-page .product-card{padding:22rpx;gap:20rpx;border-radius:20rpx}
.detail-page .product-title,.detail-page .block-heading>text:first-child,.detail-page .sheet-title,.detail-page .month-control{font-family:-apple-system,BlinkMacSystemFont,'PingFang SC','Microsoft YaHei',sans-serif;letter-spacing:0}
.detail-page .product-title{font-size:32rpx;font-weight:600;line-height:1.45;overflow-wrap:anywhere}
.detail-page .product-image{width:150rpx;height:154rpx;border-radius:12rpx}
.detail-page .product-subtitle{font-size:23rpx;margin:9rpx 0;line-height:1.6}
.detail-page .product-badges{gap:6rpx}.detail-page .product-badges text{font-size:19rpx;line-height:1.5;padding:4rpx 8rpx}
.detail-page .selection-card{padding:26rpx 24rpx;border-radius:20rpx;margin-top:18rpx}
.detail-page .block-heading{margin-bottom:18rpx;gap:12rpx;align-items:center}
.detail-page .block-heading>text:first-child{font-size:30rpx;font-weight:600;padding-left:0;border-left:0;flex-shrink:0}
.detail-page .block-hint{font-size:21rpx;line-height:1.5;min-width:0}
.detail-page .date-picker-row{gap:12rpx}
.detail-page .few-dates .date-strip-inner{display:flex;width:100%;box-sizing:border-box;gap:12rpx}
.detail-page .few-dates .date-option{flex:1;min-width:0;width:auto}
.detail-page .date-option{min-height:136rpx;width:140rpx;border-radius:13rpx;padding:12rpx 8rpx}
.detail-page .date-number{font-size:30rpx}.detail-page .date-week{font-size:22rpx}.detail-page .date-price{font-size:22rpx}
.detail-page .calendar-entry{flex-basis:100rpx;border-radius:13rpx}
.detail-page .calendar-entry text:first-child{font-size:27rpx}.detail-page .calendar-entry text:last-child{font-size:21rpx}
.detail-page .session-heading,.detail-page .ticket-heading{margin-top:28rpx}
.detail-page .section-placeholder{padding:8rpx 0 2rpx;font-size:23rpx;line-height:1.6;color:#aaa19a}
.detail-page .pending-selection .ticket-heading{margin-top:24rpx}
.detail-page .session-option{font-size:28rpx;min-height:78rpx;line-height:78rpx}
.detail-page .ticket-option{padding:20rpx 18rpx;min-height:194rpx}.detail-page .ticket-name{font-size:27rpx;line-height:1.5;word-break:normal;overflow-wrap:anywhere}
.detail-page .ticket-stock{margin:8rpx 0 18rpx}.detail-page .ticket-price text{font-size:35rpx}
.detail-page .notice-card{border-radius:20rpx;padding:24rpx;margin-top:18rpx}.detail-page .notice-card .block-heading>text:first-child{font-size:28rpx}
.detail-page .notice-short{font-size:22rpx;line-height:1.7}
.detail-page .booking-bar{padding:14rpx 22rpx calc(14rpx + env(safe-area-inset-bottom));gap:16rpx}
.detail-page .bar-tools{flex:0 0 288rpx;min-width:0;justify-content:space-between}.detail-page .bar-tools>view{min-width:88rpx;min-height:80rpx;justify-content:center;font-size:20rpx;gap:2rpx}
.detail-page .reserve-button{flex:1;min-width:0;line-height:84rpx;height:84rpx;padding:0 16rpx;font-size:30rpx;border-radius:44rpx;white-space:nowrap}
.detail-page .calendar-sheet{max-height:82vh;max-height:82dvh;overscroll-behavior:contain}
@media(max-width:360px){.detail-page .block-hint{font-size:19rpx}.detail-page .bar-tools{flex-basis:260rpx}.detail-page .reserve-button{font-size:28rpx}.detail-page .product-title{font-size:30rpx}}
.ticket-kind{display:block;font-size:21rpx;color:#a19488;margin:5rpx 0 0}.detail-page .ticket-grid{margin-top:8rpx}

/* Compact single-page checkout. */
.detail-page .product-card { padding:18rpx 22rpx; gap:18rpx; }
.detail-page .product-image { width:108rpx;height:112rpx; }
.detail-page .product-title { font-size:30rpx; }
.detail-page .product-subtitle { margin:6rpx 0;font-size:21rpx; }
.detail-page .selection-card { padding:24rpx 22rpx;margin-top:18rpx; }
.detail-page .block-heading { margin-bottom:18rpx; }
.detail-page .block-heading > text:first-child { font-size:28rpx; }
.detail-page .session-heading,.detail-page .ticket-heading { margin-top:26rpx; }
.detail-page .date-option { min-height:120rpx;padding:12rpx 6rpx; }
.detail-page .ticket-grid { display:flex;flex-direction:column;gap:10rpx; }
.detail-page .ticket-option { display:flex;flex-direction:row;align-items:center;gap:14rpx;min-height:80rpx;padding:18rpx 20rpx; }
.detail-page .ticket-name { font-size:26rpx;flex-shrink:0; }
.detail-page .ticket-kind,.detail-page .ticket-stock { font-size:20rpx;margin:0; }
.detail-page .ticket-price { margin:0 18rpx 0 auto;white-space:nowrap;font-size:20rpx; }
.detail-page .ticket-price > text { font-size:29rpx; }
.detail-page .selected-tick { width:28rpx;height:28rpx;line-height:28rpx;font-size:19rpx; }
.guest-card { background:#fffcf7;border:1rpx solid #e8d9c3;border-radius:18rpx;padding:24rpx 22rpx;margin-top:18rpx; }
.quantity-card { display:flex;align-items:center;justify-content:space-between;gap:16rpx;padding-top:20rpx;padding-bottom:20rpx; }
.compact-title { font-size:28rpx;font-weight:600;color:#38251f; }
.quantity-caption { display:block;font-size:20rpx;color:#a18b75;margin-top:6rpx; }
.quantity-control { display:flex;align-items:center;gap:22rpx; }
.quantity-control button { width:60rpx;height:60rpx;line-height:60rpx;padding:0;margin:0;border-radius:8rpx;background:#f4ecdf;color:#62382b;font-size:30rpx; }
.quantity-control button[disabled] { color:#c9baaa;background:#f7f2eb; }
.quantity-control > text { min-width:24rpx;text-align:center;font-size:28rpx; }
.guest-heading { display:flex;align-items:center;justify-content:space-between;gap:10rpx;margin-bottom:10rpx; }
.guest-heading > text:last-child { font-size:19rpx;color:#a18b75; }
.guest-field { display:flex;align-items:center;gap:16rpx;min-height:88rpx;border-bottom:1rpx solid #efe4d4; }
.guest-label { width:126rpx;flex-shrink:0;font-size:25rpx;color:#6a5241; }
.guest-field input { flex:1;min-width:0;font-size:25rpx;height:70rpx; }
.field-invalid { border-bottom-color:#ae5044; }
.field-error { display:block;font-size:20rpx;color:#a3382e;line-height:1.6;margin:6rpx 0; }
.guest-note { display:block;font-size:19rpx;color:#a18b75;line-height:1.7;margin-top:16rpx; }
.detail-page .compact-notice { margin-top:18rpx;padding:22rpx; }
.compact-notice .notice-short { font-size:21rpx;line-height:1.7; }
.booking-agreement { display:flex;flex-wrap:wrap;align-items:center;gap:6rpx;font-size:20rpx;color:#9b846d;padding:22rpx 4rpx;line-height:1.7; }
.agreement-check { display:flex;align-items:center;gap:5rpx; }
.agreement-check checkbox { transform:scale(.75);transform-origin:left center;width:38rpx; }
.agreement-link { color:#85503c;padding:5rpx 0; }
.detail-page .unified-checkout { display:flex;justify-content:space-between;gap:20rpx;padding:18rpx 28rpx calc(18rpx + env(safe-area-inset-bottom));background:#fffcf7; }
.checkout-total { min-width:0;flex:1; }
.total-caption { display:block;font-size:19rpx;color:#a18b75; }
.checkout-price { display:block;font-size:39rpx;line-height:1.4;color:#842e29;font-weight:650;font-variant-numeric:tabular-nums; }
.detail-page .unified-checkout .reserve-button { flex:0 0 310rpx;margin:0;height:84rpx;line-height:84rpx;border-radius:44rpx;font-size:28rpx; }
/* Booking layout: calm sections and one consistent selection color. */
.detail-page.detail-page { padding: 0 24rpx calc(220rpx + env(safe-area-inset-bottom)); background: #f8f4ee; color: #333330; font-family: -apple-system, BlinkMacSystemFont, 'PingFang SC', 'Microsoft YaHei', sans-serif; }
.detail-page .product-card { display: flex; align-items: center; gap: 22rpx; padding: 30rpx 8rpx 26rpx; margin: 0; border: 0; border-radius: 0; background: transparent; box-shadow: none; }
.detail-page .product-title { font-family: inherit; font-size: 34rpx; font-weight: 600; letter-spacing: 0; }
.detail-page .product-subtitle { font-size: 23rpx; color: #91877e; margin: 10rpx 0 0; }
.detail-page .selection-card { border: 1rpx solid #eee7de; border-radius: 24rpx; box-shadow: 0 6rpx 24rpx #62402c04; margin: 0; padding: 28rpx 24rpx; background: #fff; }
.detail-page .block-heading > text:first-child { font-family: inherit; border: 0; padding: 0; font-size: 28rpx; font-weight: 600; letter-spacing: 0; }
.detail-page .block-hint { font-size: 21rpx; color: #91877e; }
.detail-page .session-heading,.detail-page .ticket-heading { margin-top: 30rpx; }
.detail-page .date-option { min-height: 120rpx; border: 1rpx solid #f0ebe5; background: #faf8f5; border-radius: 16rpx; color: #454540; }
.detail-page .date-week { color: #82827b; font-size: 22rpx; }
.detail-page .date-price { color: #777770; font-size: 20rpx; }
.detail-page .date-number { font-size: 28rpx; }
.detail-page .calendar-entry { flex: 0 0 110rpx; border: 1rpx solid #eee7de; border-radius: 16rpx; background: #fdfbf8; box-shadow: none; color: #84786d; }
.detail-page .calendar-entry text:first-child { font-size: 23rpx; font-weight: 400; }
.detail-page .calendar-entry text:last-child { color: #999991; font-size: 30rpx; }
.detail-page .session-option { background: #faf8f5; border: 1rpx solid #f0ebe5; color: #454540; font-size: 26rpx; line-height: 72rpx; }
.detail-page .active { border-color: #c58c80 !important; background: #fcf2ed !important; color: #963f38 !important; }
.detail-page .active .date-week,.detail-page .active .date-number { color: #963f38; }
.detail-page .ticket-grid { gap: 12rpx; }
.detail-page .ticket-option { flex-wrap: wrap; min-height: 90rpx; padding: 20rpx 18rpx; border: 1rpx solid #f0ebe5; border-radius: 16rpx; background: #faf8f5; gap: 12rpx; }
.detail-page .ticket-option.active { border-color: #c58c80 !important; }
.detail-page .ticket-name { font-size: 27rpx; font-weight: 600; color: #423830; }
.detail-page .ticket-stock { color: #963f38; font-size: 20rpx; }
.detail-page .ticket-kind { color: #91877e; }
.detail-page .ticket-price { color: #8f3d35; margin: 0 8rpx 0 auto; }
.detail-page .ticket-price > text { font-size: 30rpx; font-weight: 600; }
.selection-radio { width: 30rpx; height: 30rpx; line-height: 30rpx; text-align: center; border: 2rpx solid #d4d4cc; border-radius: 50%; color: white; font-size: 20rpx; flex-shrink: 0; }
.selection-radio.checked { background: #963f38; border-color: #963f38; }
.detail-page .guest-card,.detail-page .notice-card { border: 1rpx solid #eee7de; border-radius: 24rpx; box-shadow: none; background: #fff; padding: 26rpx 24rpx; margin-top: 20rpx; }
.compact-title { color: #333330; font-size: 28rpx; }
.quantity-caption,.guest-heading > text:last-child,.guest-note { color: #91877e; font-size: 21rpx; }
.quantity-control { gap: 20rpx; }
.quantity-control button { background: #f5eee5; color: #454540; width: 56rpx; height: 56rpx; line-height: 56rpx; }
.quantity-control button[disabled] { background: #f7f7f5; color: #b8b8b1; }
.guest-heading { flex-wrap: wrap; row-gap: 10rpx; margin-bottom: 18rpx; }
.guest-field { min-height: 100rpx; border-color: #eeeee9; }
.guest-label { width: 130rpx; color: #5e5e58; }
.guest-field input { font-size: 26rpx; }
.guest-note { margin-top: 20rpx; line-height: 1.7; }
.field-invalid { border-color: #963f38; }
.field-error { color: #963f38; }
.detail-page .notice-short,.detail-page .notice-body { color: #91877e; }
.booking-agreement { padding: 24rpx 32rpx; color: #91877e; }
.agreement-link { color: #963f38; }
.detail-page .unified-checkout { flex-wrap: wrap; column-gap: 20rpx; row-gap: 12rpx; background: #fff; border-color: #eeeee9; box-shadow: none; padding: 16rpx 32rpx calc(16rpx + env(safe-area-inset-bottom)); }
.checkout-summary { flex: 0 0 100%; color: #777770; font-size: 21rpx; line-height: 1.5; }
.total-caption { color: #91877e; font-size: 20rpx; }
.checkout-price { font-size: 36rpx; color: #963f38; }
.detail-page .unified-checkout .reserve-button { flex: 0 0 300rpx; border-radius: 44rpx; background: #963f38; color: #fff; box-shadow: none; font-size: 28rpx; }
.detail-page .sheet-title,.detail-page .month-control { font-family: inherit; }
.detail-page .calendar-sheet { background: #fff; }
.calendar-price { color: #963f38; }
.detail-page .product-image { width: 124rpx; height: 144rpx; border-radius: 14rpx; flex-shrink: 0; }
</style>
