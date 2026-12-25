<template>
  <section class="agreements" v-loading="busy">
    <header class="row">
      <div
        ><h2>协议管理</h2>
        <p v-if="state"
          >当前生效 · {{ label(state.active.version) }}
          <span v-if="state.active.effectiveDate"> · {{ state.active.effectiveDate }} 起</span></p
        >
      </div>
      <div v-if="state" class="actions">
        <el-button v-if="writable" @click="copyOpen = true">复制其他小程序协议</el-button>
        <el-button @click="historyOpen = true">历史版本</el-button>
        <el-button v-if="canReadConsents" @click="openConsents(1)">同意记录</el-button>
      </div>
    </header>
    <el-alert v-if="error" type="error" :title="error" :closable="false">
      <el-button link type="primary" @click="reload">重新加载</el-button>
    </el-alert>
    <template v-if="state">
      <el-alert
        v-if="pending"
        :closable="false"
        type="warning"
        :title="
          'V' +
          pending.versionNo +
          ' 将于 ' +
          pending.effectiveDate +
          ' 生效。再次发布会替换这次计划。'
        "
      />
      <section class="form-grid">
        <label
          >运营主体<el-input
            v-model="form.operator"
            maxlength="100"
            :disabled="!writable"
            placeholder="填写公司全称"
        /></label>
        <label
          >联系电话<el-input
            v-model="form.phone"
            maxlength="40"
            :disabled="!writable"
            placeholder="电话、邮箱至少填写一种"
        /></label>
        <label
          >联系邮箱<el-input
            v-model="form.email"
            maxlength="120"
            :disabled="!writable"
            placeholder="用于用户联系"
        /></label>
      </section>
      <div class="row">
        <el-radio-group v-model="doc" aria-label="选择协议">
          <el-radio-button value="terms">用户服务协议</el-radio-button>
          <el-radio-button value="privacy">隐私政策</el-radio-button>
        </el-radio-group>
        <el-button link type="primary" @click="preview(state.active)">查看当前生效内容</el-button>
      </div>
      <div class="workspace-grid">
        <div v-if="writable" class="edit-area">
          <TicketAgreementEditor :key="editorKey + doc" v-model="form[doc]" />
          <p>两份协议一起发布。支持标题、加粗和列表，粘贴时只保留文字。</p>
        </div>
        <article class="preview">
          <small>草稿预览</small>
          <h3>{{ titles[doc] }}</h3>
          <p v-if="form.operator">{{ form.operator }}</p>
          <p v-if="form.phone || form.email">{{ contact(form) }}</p>
          <div v-dompurify-html="form[doc]" class="body-copy"></div>
        </article>
      </div>
      <footer v-if="writable" class="row">
        <div>
          <span>生效日期 </span>
          <el-date-picker
            v-model="effective"
            type="date"
            :editable="false"
            placeholder="发布后立即生效"
            value-format="YYYY-MM-DD"
            :disabled-date="past"
          />
          <p>按北京时间生效。保存草稿不影响小程序。</p>
        </div>
        <div class="actions">
          <small>{{
            dirty
              ? '有未保存的修改'
              : state.updatedAt
                ? '上次保存 ' + state.updatedAt
                : '当前为初始文案'
          }}</small>
          <el-button :disabled="!dirty" @click="save(false)">保存草稿</el-button>
          <el-button type="primary" @click="save(true)">保存并发布</el-button>
        </div>
      </footer>
    </template>
    <el-dialog
      v-model="copyOpen"
      title="复制其他小程序的生效协议"
      width="min(460px, 92vw)"
      append-to-body
    >
      <el-select v-model="source" placeholder="选择来源小程序" style="width: 100%">
        <el-option
          v-for="c in channels.filter((c) => c.id && c.id !== channelId)"
          :key="c.id"
          :value="c.id!"
          :label="c.name"
        />
      </el-select>
      <p>将替换当前编辑区的两份正文，保留本小程序的主体和联系方式。请核对后再发布。</p>
      <template #footer
        ><el-button @click="copyOpen = false">取消</el-button>
        <el-button type="primary" :disabled="!source" :loading="busy" @click="copy"
          >复制到编辑区</el-button
        ></template
      >
    </el-dialog>
    <el-drawer v-model="historyOpen" title="历史版本" size="min(600px, 96vw)" append-to-body>
      <div v-for="v in state?.history" :key="v.versionNo" class="record row">
        <div
          ><b>V{{ v.versionNo }}</b> ·
          {{
            v.cancelled
              ? '计划已替换'
              : v.versionNo === state?.active.version
                ? '生效中'
                : v.versionNo === pending?.versionNo
                  ? '待生效'
                  : '历史版本'
          }}
          <p>发布于 {{ v.publishedAt }} · 生效日期 {{ v.effectiveDate }}</p>
        </div>
        <el-button link type="primary" :loading="busy" @click="viewVersion(v.versionNo)"
          >查看</el-button
        >
      </div>
      <div class="record row"
        ><b>初始版本</b><el-button link type="primary" @click="viewVersion(0)">查看</el-button></div
      >
    </el-drawer>
    <el-dialog
      v-model="viewOpen"
      :title="view ? label(view.version) : '协议预览'"
      width="min(710px, 95vw)"
      append-to-body
    >
      <article v-if="view" class="reading">
        <p>{{ view.content.operator }} {{ contact(view.content) }}</p>
        <p v-if="view.publishedAt"
          >更新于 {{ view.publishedAt }} · 生效日期 {{ view.effectiveDate }}</p
        >
        <template v-for="(name, key) in titles" :key="key">
          <h2>{{ name }}</h2
          ><div v-dompurify-html="view.content[key]" class="body-copy"></div>
        </template>
      </article>
      <template #footer>
        <el-button @click="viewOpen = false">关闭</el-button>
        <el-button v-if="writable" type="primary" @click="restore">恢复到编辑区</el-button>
      </template>
    </el-dialog>
    <el-drawer v-model="consentsOpen" title="用户同意记录" size="min(540px, 96vw)" append-to-body>
      <p>记录本小程序完成手机号登录时确认的两份协议，时间为北京时间。</p>
      <el-table v-loading="busy" :data="records.slice(0, 20)">
        <el-table-column label="用户编号" prop="identityId" min-width="90" />
        <el-table-column label="协议版本" width="105"
          ><template #default="{ row }"
            ><el-button link type="primary" @click="viewVersion(row.versionNo)">{{
              label(row.versionNo)
            }}</el-button></template
          ></el-table-column
        >
        <el-table-column label="同意时间" prop="acceptedAt" min-width="170" />
      </el-table>
      <div class="row record"
        ><el-button :disabled="busy || page <= 1" @click="openConsents(page - 1)">上一页</el-button>
        <span>第 {{ page }} 页</span
        ><el-button :disabled="busy || records.length <= 20" @click="openConsents(page + 1)"
          >下一页</el-button
        ></div
      >
    </el-drawer>
  </section>
</template>
<script setup lang="ts">
import { computed, onMounted, ref, defineAsyncComponent } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { checkPermi } from '@/utils/permission'
import type { Channel } from '@/api/ticket'
import {
  getAgreements,
  getAgreementVersion,
  getConsents,
  writeAgreements,
  type AgreementState,
  type AgreementVersion,
  type AgreementContent,
  type DocumentKey,
  type Consent
} from '@/api/ticket/agreements'
const TicketAgreementEditor = defineAsyncComponent(() => import('./TicketAgreementEditor.vue'))
const props = defineProps<{ channelId: number; channels: Channel[] }>()
const writable = checkPermi(['ticket:config:update'])
const canReadConsents = checkPermi(['ticket:order:query'])
const state = ref<AgreementState>()
const form = ref<AgreementContent>({ operator: '', phone: '', email: '', terms: '', privacy: '' })
const doc = ref<DocumentKey>('terms'),
  editorKey = ref(0),
  effective = ref('')
const titles = { terms: '用户服务协议', privacy: '隐私政策' }
const error = ref(''),
  busy = ref(false),
  source = ref<number>()
const historyOpen = ref(false),
  copyOpen = ref(false),
  viewOpen = ref(false),
  consentsOpen = ref(false)
const view = ref<AgreementVersion>(),
  records = ref<Consent[]>([]),
  page = ref(1)
const pending = computed(() =>
  state.value?.history.find((v) => !v.cancelled && v.effectiveDate > state.value!.today)
)
const dirty = computed(
  () =>
    !!state.value &&
    (JSON.stringify(form.value) !== JSON.stringify(state.value.draft) ||
      (effective.value || '') !== state.value.effectiveDate)
)
const label = (version: number) => (version ? 'V' + version : '初始版本')
const contact = (v: AgreementContent) => [v.phone, v.email].filter(Boolean).join(' · ')
const past = (date: Date) => date.getTime() < new Date(state.value!.today + 'T00:00:00').getTime()
async function leave() {
  if (busy.value) return false
  if (!dirty.value) return true
  return ElMessageBox.confirm('当前修改还未保存，继续将放弃这些修改。', '放弃修改？', {
    confirmButtonText: '放弃修改',
    cancelButtonText: '继续编辑'
  }).then(
    () => true,
    () => false
  )
}
defineExpose({ leave })
function fill(data: AgreementState) {
  state.value = data
  form.value = { ...data.draft }
  effective.value = data.effectiveDate
  editorKey.value++
}
async function reload() {
  if (!(await leave())) return
  busy.value = true
  error.value = ''
  try {
    fill(await getAgreements(props.channelId))
  } catch {
    error.value = '协议加载失败，请稍后重试'
  } finally {
    busy.value = false
  }
}
async function save(publish: boolean) {
  if (!writable || busy.value || !state.value) return
  const content = { ...form.value }
  if (publish) {
    if (!content.operator.trim() || !(content.phone.trim() || content.email.trim()))
      return ElMessage.warning('请填写运营主体和至少一种联系方式')
    if (
      ![content.terms, content.privacy].every((s) =>
        new DOMParser().parseFromString(s, 'text/html').body.textContent?.trim()
      )
    )
      return ElMessage.warning('请填写两份协议正文')
    const name = props.channels.find((c) => c.id === props.channelId)?.name
    const when = effective.value ? effective.value + ' 生效' : '立即生效'
    if (
      !(await ElMessageBox.confirm(
        '将为「' +
          name +
          '」发布两份协议，' +
          when +
          '。请确认该小程序已更新到支持动态协议的版本。' +
          (pending.value ? '本次发布会替换待生效版本。' : ''),
        '确认发布',
        { confirmButtonText: '确认发布', cancelButtonText: '取消' }
      ).then(
        () => true,
        () => false
      ))
    )
      return
  }
  busy.value = true
  error.value = ''
  try {
    fill(
      await writeAgreements(publish, {
        channelId: props.channelId,
        revision: state.value.revision,
        content,
        effectiveDate: effective.value || ''
      })
    )
    ElMessage.success(
      publish ? (pending.value ? '已发布，将按指定日期生效' : '两份协议已生效') : '已保存草稿'
    )
  } catch (e) {
    error.value = e instanceof Error ? e.message : '保存失败，请重试'
  } finally {
    busy.value = false
  }
}
function preview(v: AgreementVersion) {
  view.value = v
  viewOpen.value = true
}
async function viewVersion(version: number) {
  busy.value = true
  try {
    preview(await getAgreementVersion(props.channelId, version))
  } catch {
    ElMessage.error('读取版本失败')
  } finally {
    busy.value = false
  }
}
async function restore() {
  if (!view.value || !(await leave())) return
  form.value = { ...view.value.content }
  effective.value = ''
  editorKey.value++
  viewOpen.value = historyOpen.value = consentsOpen.value = false
  ElMessage.success('已恢复至编辑区，尚未保存或发布')
}
async function copy() {
  if (!source.value || busy.value) return
  busy.value = true
  try {
    const { terms, privacy } = (await getAgreements(source.value)).active.content
    form.value = { ...form.value, terms, privacy }
    editorKey.value++
    copyOpen.value = false
    ElMessage.success('已复制正文，请核对后保存')
  } catch {
    ElMessage.error('读取来源协议失败')
  } finally {
    busy.value = false
  }
}
async function openConsents(n: number) {
  busy.value = true
  try {
    records.value = await getConsents(props.channelId, n)
    page.value = n
    consentsOpen.value = true
  } catch {
    ElMessage.error('读取同意记录失败')
  } finally {
    busy.value = false
  }
}
onMounted(reload)
</script>
<style scoped>
.agreements {
  color: #203d38;
  display: grid;
  gap: 20px;
  min-width: 0;
  padding: 6px 0 16px;
}
.row,
.actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
}
.row {
  justify-content: space-between;
}
.actions .el-button {
  margin: 0;
}
h2 {
  margin: 0;
  font-size: 20px;
}
p,
small {
  color: #71847e;
  font-size: 13px;
  line-height: 1.65;
  margin: 6px 0 0;
}
.form-grid,
.workspace-grid {
  display: grid;
  gap: 18px;
  grid-template-columns: 1.3fr 1fr 1fr;
}
label {
  display: grid;
  gap: 8px;
  font-size: 14px;
}
.workspace-grid {
  grid-template-columns: minmax(0, 1.55fr) minmax(290px, 1fr);
}
.preview,
.reading {
  padding: 20px 22px;
  background: #f6f8f6;
  border-radius: 12px;
  max-height: 440px;
  overflow: auto;
  overflow-wrap: anywhere;
}
.preview {
  box-sizing: border-box;
}
.preview h3 {
  margin: 6px 0;
  font-size: 19px;
}
.reading {
  max-height: 60vh;
}
.reading h2 {
  margin: 20px 0 12px;
}
.body-copy {
  line-height: 1.8;
  font-size: 14px;
  color: #35443e;
}
.body-copy :deep(p) {
  margin: 10px 0;
}
.body-copy :deep(h3) {
  font-size: 16px;
  margin: 16px 0 4px;
}
.body-copy :deep(ul) {
  list-style: disc;
  padding-left: 20px;
}
.body-copy :deep(ol) {
  list-style: decimal;
  padding-left: 20px;
}
.record,
footer {
  border-top: 1px solid #e4ebe7;
  padding: 16px 0 0;
}
.record {
  padding-bottom: 14px;
}
@media (max-width: 950px) {
  .workspace-grid,
  .form-grid {
    grid-template-columns: 1fr;
  }
}
</style>
