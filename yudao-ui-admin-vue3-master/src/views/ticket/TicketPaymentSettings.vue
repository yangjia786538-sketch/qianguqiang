<template>
  <section v-loading="loading" class="payment-settings">
    <div class="heading"
      ><div><h2>微信支付</h2><p>统一配置收款商户，在此保存并启用真实支付。</p></div
      ><div class="heading-actions"
        ><el-tag v-if="state" :type="state.simulated ? 'warning' : 'success'">{{
          state.simulated ? '模拟支付' : '真实支付已启用'
        }}</el-tag
        ><el-button :disabled="busy || dirty" @click="check">检查配置</el-button></div
      ></div
    >
    <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon class="notice"
      ><el-button v-if="!state" link @click="load">重新加载</el-button></el-alert
    >
    <template v-if="state">
      <div class="merchant-panel">
        <div class="panel-heading"
          ><div
            ><span class="step">01</span><h3>收款商户</h3
            ><el-tag size="small" :type="state.ready ? 'success' : 'info'">{{
              state.ready ? '资料已齐全' : '待完善'
            }}</el-tag></div
          ><el-link
            href="https://pay.wechatpay.cn/doc/v3/merchant/4013070756"
            target="_blank"
            :underline="false"
            >参数获取说明 ↗</el-link
          ></div
        >
        <el-form label-position="top" :disabled="busy || !canEdit" @submit.prevent="save(false)">
          <div class="form-grid">
            <el-form-item label="商户名称" required
              ><el-input
                v-model="form.merchantName"
                placeholder="方便识别的收款商户名称"
                maxlength="80"
            /></el-form-item>
            <el-form-item label="微信支付商户号" required
              ><el-input
                v-model="form.merchantId"
                placeholder="填写商户平台的商户号"
                :disabled="state.merchantLocked"
                maxlength="20"
              /><small v-if="state.merchantLocked"
                >已有收款关联，商户号已锁定。</small
              ></el-form-item
            >
            <el-form-item label="后台HTTPS域名" required
              ><el-input v-model="form.publicBaseUrl" placeholder="https://admin.xaygn.cn" /><small
                >系统据此生成支付及退款回调地址。</small
              ></el-form-item
            >
            <el-form-item label="商户费率（%）"
              ><el-input-number
                v-model="form.feeRate"
                :min="0"
                :max="100"
                :precision="2"
                :step="0.1"
                controls-position="right"
              /><small>按商户平台填写，用于支付对账。</small></el-form-item
            >
            <el-form-item label="APIv3密钥"
              ><el-input
                v-model="form.apiV3Key"
                type="password"
                show-password
                autocomplete="new-password"
                :placeholder="
                  state.apiV3KeyConfigured ? '已加密保存，留空保留原密钥' : '填写32位APIv3密钥'
                "
                maxlength="32"
              /><small>保存后不回显密钥。</small></el-form-item
            >
            <el-form-item label="微信支付公钥ID"
              ><el-input
                v-model="form.publicKeyId"
                placeholder="PUB_KEY_ID_…"
                maxlength="160"
              /><small>请与商户API证书序列号区分。</small></el-form-item
            >
            <el-form-item label="商户API证书"
              ><TicketPaymentFile
                v-model="form.merchantCertificate"
                :configured="state.certificateConfigured"
                label="选择商户API证书"
                expected-name="apiclient_cert.pem"
                marker="-----BEGIN CERTIFICATE-----"
                :disabled="busy || !canEdit"
            /></el-form-item>
            <el-form-item label="商户API私钥"
              ><TicketPaymentFile
                v-model="form.privateKeyContent"
                :configured="state.privateKeyConfigured"
                label="选择商户API私钥"
                expected-name="apiclient_key.pem"
                marker="PRIVATE KEY-----"
                :disabled="busy || !canEdit"
            /></el-form-item>
            <el-form-item label="微信支付公钥"
              ><TicketPaymentFile
                v-model="form.publicKeyContent"
                :configured="state.publicKeyConfigured"
                label="选择微信支付公钥"
                expected-name="pub_key.pem"
                marker="-----BEGIN PUBLIC KEY-----"
                :disabled="busy || !canEdit"
            /></el-form-item>
            <div class="certificate-info"
              ><span>商户证书</span
              ><template v-if="state.certificateSerial"
                ><strong>{{ state.certificateSerial }}</strong
                ><small>有效期至 {{ expiryDate }}</small></template
              ><small v-else>选择证书后，保存时自动识别序列号并校验私钥。</small></div
            >
          </div>
        </el-form>
        <div class="readiness" :class="{ ready: state.ready }"
          ><strong>{{ state.ready ? '本地配置检查通过' : '待补齐' }}</strong
          ><span>{{
            state.ready
              ? state.simulated
                ? '证书及私钥检查通过。完成下方小程序关联后，即可保存并启用。'
                : '配置检查通过，当前已启用真实支付。'
              : state.blockers.join('、')
          }}</span></div
        >
      </div>
      <div class="program-panel">
        <div class="panel-heading"
          ><div
            ><span class="step">02</span><h3>关联小程序</h3
            ><span class="count"
              >{{ state.programs.filter((p) => p.associated).length }} /
              {{ state.programs.length }}</span
            ></div
          ><el-input
            v-model="keyword"
            clearable
            placeholder="搜索名称或AppID"
            class="program-search"
        /></div>
        <p class="program-help"
          >关联前，请在微信商户平台完成对应AppID的授权绑定。这里管理本系统的收款关联。</p
        >
        <el-table :data="pagedPrograms" size="small" class="program-table"
          ><el-table-column label="小程序" min-width="180"
            ><template #default="{ row }"
              ><strong>{{ row.name }}</strong
              ><small class="appid">{{ row.appid }}</small></template
            ></el-table-column
          ><el-table-column label="配置状态" width="160"
            ><template #default="{ row }"
              ><el-tag
                size="small"
                :type="
                  row.paymentStatus === 'READY'
                    ? 'success'
                    : row.paymentStatus === 'DISABLED'
                      ? 'warning'
                      : 'info'
                "
                >{{
                  row.paymentStatus === 'READY'
                    ? '已关联'
                    : row.paymentStatus === 'DISABLED'
                      ? '需检查关联'
                      : '未关联'
                }}</el-tag
              ><small v-if="row.associated && row.paymentProblem" class="program-problem">{{
                row.paymentProblem
              }}</small></template
            ></el-table-column
          ><el-table-column label="操作" width="130" align="right"
            ><template #default="{ row }"
              ><el-button
                v-if="!row.associated && canEdit"
                link
                type="primary"
                :disabled="!state.ready || dirty || busy"
                :loading="connectingId === row.id"
                @click="connect(row)"
                >关联商户配置</el-button
              ><el-button v-else-if="row.associated" link @click="callbackProgram = row"
                >回调地址</el-button
              ><span v-else>—</span></template
            ></el-table-column
          ></el-table
        >
        <el-pagination
          v-if="filteredPrograms.length > 10"
          v-model:current-page="page"
          :page-size="10"
          :total="filteredPrograms.length"
          layout="total, prev, pager, next"
          class="pagination"
        />
      </div>
      <div class="form-footer payment-actions">
        <div class="activation-summary">
          <strong>{{ state.simulated ? '启用真实支付' : '正在使用真实支付' }}</strong>
          <small v-if="!state.simulated">保存后更新当前收款配置，历史订单保留原支付方式。</small>
          <small v-else-if="dirty">保存时将校验商户资料和已启用小程序的收款关联。</small>
          <small v-else-if="state.canActivate">资料与收款关联已齐全，可直接启用。</small>
          <small v-else class="activation-blockers"
            >需完成：{{ (state.activationBlockers || state.blockers).join('、') }}</small
          >
        </div>
        <div v-if="canEdit" class="action-buttons">
          <el-button v-if="dirty" :disabled="busy" @click="restore">撤销修改</el-button>
          <el-button
            v-if="state.simulated"
            :loading="saving"
            :disabled="!dirty || busy"
            @click="save(false)"
            >仅保存配置</el-button
          >
          <el-button
            type="primary"
            :loading="saving"
            :disabled="busy || (state.simulated ? !dirty && !state.canActivate : !dirty)"
            @click="save(state.simulated)"
          >
            {{ state.simulated ? '保存并启用真实支付' : '保存修改' }}
          </el-button>
        </div>
      </div>
    </template>
    <el-dialog v-model="callbacksOpen" title="支付与退款回调" width="680px" destroy-on-close
      ><template v-if="callbackProgram"
        ><p>{{ callbackProgram.name }} · {{ callbackProgram.appid }}</p
        ><div v-for="item in callbackItems" :key="item.label" class="callback-item"
          ><span>{{ item.label }}</span
          ><div
            ><code>{{ item.url }}</code
            ><el-button link type="primary" @click="copy(item.url)">复制</el-button></div
          ></div
        ><el-alert
          title="地址由系统自动生成；微信支付回调经过原支付模块验签和解密。"
          type="info"
          :closable="false" /></template
    ></el-dialog>
  </section>
</template>
<script setup lang="ts">
import { computed, onMounted, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { onBeforeRouteLeave } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { checkPermi } from '@/utils/permission'
import * as api from '@/api/ticket/payment'
import TicketPaymentFile from './TicketPaymentFile.vue'
const emit = defineEmits<{ 'mode-change': [simulated: boolean] }>()
const state = ref<api.PaymentSettings>()
const loading = ref(false),
  saving = ref(false),
  checking = ref(false),
  connectingId = ref<number>(),
  error = ref('')
const canEdit = computed(() => checkPermi(['ticket:payment:update']))
const busy = computed(
  () => loading.value || saving.value || checking.value || connectingId.value !== undefined
)
const form = reactive<api.MerchantUpdate>({
  revision: 0,
  merchantName: '',
  merchantId: '',
  publicBaseUrl: '',
  feeRate: 0.6,
  apiV3Key: '',
  merchantCertificate: '',
  privateKeyContent: '',
  publicKeyId: '',
  publicKeyContent: ''
})
const saved = ref('')
const dirty = computed(() => !!state.value && JSON.stringify(form) !== saved.value)
const keyword = ref(''),
  page = ref(1)
const filteredPrograms = computed(() =>
  (state.value?.programs || []).filter((p) =>
    (p.name + p.appid).toLowerCase().includes(keyword.value.trim().toLowerCase())
  )
)
const pagedPrograms = computed(() =>
  filteredPrograms.value.slice((page.value - 1) * 10, page.value * 10)
)
watch(keyword, () => {
  page.value = 1
})
const expiryDate = computed(() => state.value?.certificateExpiresAt?.slice(0, 10) || '')
function clearSecrets() {
  form.apiV3Key = ''
  form.merchantCertificate = ''
  form.privateKeyContent = ''
  form.publicKeyContent = ''
}
function accept(data: api.PaymentSettings) {
  const modeChanged = state.value?.simulated !== data.simulated
  state.value = data
  if (modeChanged) emit('mode-change', data.simulated)
  Object.assign(form, {
    revision: data.revision,
    merchantName: data.merchantName,
    merchantId: data.merchantId,
    publicBaseUrl: data.publicBaseUrl || (location.protocol === 'https:' ? location.origin : ''),
    feeRate: data.feeRate,
    publicKeyId: data.publicKeyId
  })
  clearSecrets()
  saved.value = JSON.stringify(form)
}
function restore() {
  if (state.value) accept(state.value)
}
async function load() {
  loading.value = true
  error.value = ''
  try {
    accept(await api.getPaymentSettings())
  } catch {
    error.value = '微信支付配置加载失败，请检查权限与网络后重试'
  } finally {
    loading.value = false
  }
}
function validateForm() {
  if (!form.merchantName.trim()) return '请填写商户名称'
  if (!/^[1-9][0-9]{5,19}$/.test(form.merchantId.trim())) return '请填写正确的微信支付商户号'
  try {
    const url = new URL(form.publicBaseUrl.trim())
    if (
      url.protocol !== 'https:' ||
      url.username ||
      url.password ||
      url.search ||
      url.hash ||
      (url.pathname !== '/' && url.pathname !== '')
    )
      return '请填写不带路径的HTTPS后台域名'
  } catch {
    return '请填写完整的HTTPS后台域名'
  }
  if (form.apiV3Key && !/^[\x21-\x7E]{32}$/.test(form.apiV3Key.trim()))
    return 'APIv3密钥必须为32位英文字符'
  if (form.publicKeyId && !/^PUB_KEY_ID_[A-Za-z0-9_]{8,128}$/.test(form.publicKeyId.trim()))
    return '请完整填写微信支付公钥ID'
  return ''
}
async function save(activateRealPayment = false) {
  if (busy.value || !canEdit.value) return
  error.value = validateForm()
  if (error.value) return
  saving.value = true
  try {
    const activate = activateRealPayment === true && state.value?.simulated === true
    if (activate) {
      try {
        await ElMessageBox.confirm(
          '启用后，所有已启用小程序的新订单将通过微信真实付款。历史测试订单保持测试状态。请确认已在微信商户平台完成对应AppID的授权绑定。',
          '启用真实支付',
          { confirmButtonText: '确认启用真实支付', cancelButtonText: '继续检查', type: 'warning' }
        )
      } catch {
        return
      }
    }
    accept(
      await api.savePaymentMerchant({
        ...form,
        merchantName: form.merchantName.trim(),
        merchantId: form.merchantId.trim(),
        publicBaseUrl: form.publicBaseUrl.trim(),
        activateRealPayment: activate
      })
    )
    if (activate && state.value?.simulated) {
      error.value = '配置已保存，真实支付尚未启用，请刷新后检查启用状态'
    } else {
      ElMessage.success(activate ? '真实支付已启用，小程序重新进入后生效' : '支付配置已保存')
    }
  } catch (failure) {
    error.value = failure instanceof Error ? failure.message : '保存失败，请重新加载后核对配置再试'
  } finally {
    saving.value = false
  }
}
async function check() {
  if (busy.value || dirty.value) return
  checking.value = true
  error.value = ''
  try {
    accept(await api.checkPaymentSettings())
    ElMessage[state.value?.ready ? 'success' : 'info'](
      state.value?.ready ? '本地配置检查通过，尚未发起真实交易' : '配置尚未齐全，请补充标记的资料'
    )
  } catch {
    error.value = '配置检查失败，请检查服务器支付密钥和权限'
  } finally {
    checking.value = false
  }
}
async function connect(program: api.PaymentProgram) {
  if (!state.value?.ready || dirty.value || busy.value || !canEdit.value) return
  try {
    await ElMessageBox.confirm(
      `将“${program.name}”关联到商户 ${state.value.merchantId}。请确认该AppID已在微信商户平台授权绑定。`,
      '关联收款配置',
      { confirmButtonText: '确认关联', type: 'info' }
    )
  } catch {
    return
  }
  connectingId.value = program.id
  error.value = ''
  try {
    accept(await api.connectPaymentProgram(program.id, state.value.revision))
    ElMessage.success('已关联商户配置，支付模式保持不变')
  } catch (failure) {
    error.value = failure instanceof Error ? failure.message : '关联失败，请核对原支付配置'
  } finally {
    connectingId.value = undefined
  }
}
const callbackProgram = ref<api.PaymentProgram>()
const callbacksOpen = computed({
  get: () => !!callbackProgram.value,
  set: (value) => {
    if (!value) callbackProgram.value = undefined
  }
})
const callbackItems = computed(() => [
  { label: '微信支付通知', url: callbackProgram.value?.orderNotifyUrl || '' },
  { label: '微信退款通知', url: callbackProgram.value?.refundNotifyUrl || '' }
])
async function copy(value: string) {
  try {
    await navigator.clipboard.writeText(value)
    ElMessage.success('已复制')
  } catch {
    ElMessage.info('请选中地址后复制')
  }
}
async function leave() {
  if (busy.value) return false
  if (!dirty.value) return true
  try {
    await ElMessageBox.confirm('离开后未保存的支付资料将丢弃。', '有未保存修改', {
      confirmButtonText: '离开',
      cancelButtonText: '继续编辑',
      type: 'warning'
    })
    clearSecrets()
    return true
  } catch {
    return false
  }
}
defineExpose({ leave })
onBeforeRouteLeave(leave)
onBeforeUnmount(clearSecrets)
onMounted(load)
</script>
<style scoped>
.payment-settings {
  color: #244d40;
  max-width: 1280px;
  margin: auto;
}
.heading,
.panel-heading,
.panel-heading > div,
.heading-actions,
.form-footer,
.form-footer > div:last-child {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}
.heading {
  margin-bottom: 18px;
}
.heading h2 {
  font-size: 23px;
  margin: 0 0 6px;
}
.heading p,
.program-help {
  font-size: 13px;
  color: #7a9085;
  margin: 0;
  line-height: 1.6;
}
.merchant-panel,
.program-panel {
  background: white;
  border: 1px solid #e0ece6;
  border-radius: 12px;
  padding: 22px 24px;
}
.program-panel {
  margin-top: 18px;
}
.payment-actions {
  flex-wrap: wrap;
  margin-top: 18px;
  padding: 18px 22px;
  border: 1px solid #d8e9e1;
  border-radius: 12px;
  background: #f6fbf8;
}
.activation-summary {
  flex: 1;
  min-width: 0;
}
.activation-summary strong {
  font-size: 14px;
}
.activation-blockers,
.program-problem {
  color: #a86925;
}
.program-problem {
  display: block;
  margin-top: 4px;
  font-size: 12px;
  line-height: 1.5;
}
.action-buttons {
  flex-shrink: 0;
  flex-wrap: wrap;
}
.panel-heading {
  margin-bottom: 18px;
}
.panel-heading > div {
  justify-content: flex-start;
}
.panel-heading h3 {
  font-size: 16px;
  margin: 0;
}
.step {
  font-size: 11px;
  color: #17805c;
  background: #eef8f3;
  border-radius: 6px;
  padding: 5px 7px;
  font-weight: 700;
}
.form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 24px;
}
.form-grid :deep(.el-form-item) {
  margin-bottom: 18px;
}
.form-grid :deep(.el-form-item__label) {
  font-size: 13px;
  font-weight: 500;
  margin-bottom: 7px;
}
.form-grid :deep(.el-input-number) {
  width: 100%;
}
.form-grid small,
.form-footer small {
  font-size: 12px;
  color: #8c9c94;
  line-height: 1.6;
  display: block;
  margin-top: 5px;
}
.certificate-info {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
  padding-top: 2px;
}
.certificate-info > span {
  font-size: 13px;
}
.certificate-info strong {
  font-size: 12px;
  overflow-wrap: anywhere;
  font-weight: 500;
  color: #657a6e;
}
.form-footer {
  border-top: 1px solid #edf2ee;
  padding-top: 17px;
  flex-wrap: wrap;
  font-size: 12px;
  color: #7b8d82;
}
.form-footer .el-button + .el-button {
  margin-left: 0;
}
.readiness {
  display: flex;
  align-items: baseline;
  gap: 12px;
  padding: 12px 14px;
  background: #faf8f2;
  border: 1px solid #f0e8d8;
  border-radius: 8px;
  font-size: 12px;
  line-height: 1.6;
  margin-top: 16px;
  color: #9b8159;
}
.readiness strong {
  white-space: nowrap;
}
.readiness.ready {
  color: #35795d;
  background: #f3faf6;
  border-color: #dceee2;
}
.count {
  font-size: 12px;
  color: #9aa79f;
}
.program-search {
  max-width: 250px;
}
.program-help {
  margin-top: -6px;
  margin-bottom: 14px;
}
.appid {
  display: block;
  font-size: 12px;
  font-weight: 400;
  color: #8c9b93;
  line-height: 1.8;
}
.program-table strong {
  font-size: 13px;
  font-weight: 500;
}
.pagination {
  justify-content: flex-end;
  margin-top: 16px;
}
.notice {
  margin-bottom: 16px;
}
.callback-item {
  margin: 18px 0;
  font-size: 13px;
}
.callback-item > span {
  color: #7a8c80;
}
.callback-item > div {
  display: flex;
  align-items: center;
  gap: 12px;
  background: #f5f9f6;
  border-radius: 6px;
  padding: 12px;
  margin-top: 7px;
}
.callback-item code {
  overflow-wrap: anywhere;
  flex: 1;
  min-width: 0;
  font-size: 12px;
}
@media (max-width: 850px) {
  .form-grid {
    grid-template-columns: 1fr;
  }
  .heading {
    align-items: flex-start;
    flex-wrap: wrap;
  }
  .merchant-panel,
  .program-panel {
    padding: 18px;
  }
  .panel-heading {
    flex-wrap: wrap;
  }
  .program-search {
    max-width: none;
  }
  .readiness {
    flex-wrap: wrap;
    gap: 4px;
  }
}
</style>
