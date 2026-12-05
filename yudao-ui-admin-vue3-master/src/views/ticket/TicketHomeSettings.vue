<template>
  <div v-loading="busy" class="home-settings">
    <el-alert v-if="error" :title="error" type="error" :closable="false"
      ><el-button link @click="load">重新加载</el-button></el-alert
    >
    <template v-if="ready">
      <div class="home-editor">
        <div class="home-heading"
          ><div><h2>首页设置</h2><p>上传首页图，保存并发布即可。</p></div
          ><el-tag :type="dirty || state.hasDraftChanges ? 'warning' : 'success'">{{
            dirty ? '有未保存修改' : state.hasDraftChanges ? '草稿未发布' : '已同步发布内容'
          }}</el-tag></div
        >
        <el-form label-position="top" :disabled="busy">
          <el-form-item label="首页图片">
            <div class="home-image-field">
              <UploadImg
                :model-value="form.bannerUrl"
                width="140px"
                height="303px"
                :image-width="750"
                :image-height="1624"
                :file-size="2"
                :file-type="['image/jpeg', 'image/png']"
                optimize-image
                :disabled="busy"
                @update:model-value="setBanner"
                ><template #empty
                  ><span>上传首页图</span><small>750 × 1624</small></template
                ></UploadImg
              >
              <div class="image-specs">
                <strong>750 × 1624 像素</strong>
                <p>JPG / PNG，2MB 以内</p>
                <p>上传自动压缩，尺寸与构图不变。</p>
                <p>自动居中铺满，无需调整位置。</p>
                <small>文字和人物避开顶部及底部按钮区域；未上传时使用默认图。</small>
              </div>
            </div>
          </el-form-item>
          <el-collapse class="optional-settings"
            ><el-collapse-item title="文字和购票设置（选填）" name="more">
              <el-form-item label="展示名称"
                ><el-input v-model="form.title" maxlength="60" show-word-limit /><el-switch
                  v-model="form.showTitle"
                  active-text="显示名称"
              /></el-form-item>
              <el-form-item label="简短介绍"
                ><el-input v-model="form.subtitle" maxlength="100" show-word-limit /><el-switch
                  v-model="form.showSubtitle"
                  active-text="显示介绍"
              /></el-form-item>
              <el-form-item label="轻微动效"
                ><el-switch v-model="form.motion" /><span class="help"
                  >关闭后展示静态主图</span
                ></el-form-item
              >
              <el-form-item label="购票按钮"
                ><el-input v-model="form.buttonText" maxlength="12" show-word-limit
              /></el-form-item>
              <el-form-item label="购票入口"
                ><el-select
                  v-model="form.targetProductId"
                  clearable
                  placeholder="进入本小程序的门票列表"
                  style="width: 100%"
                  ><el-option
                    v-for="p in products.filter((p) => p.enabled)"
                    :key="p.id"
                    :label="p.name"
                    :value="p.id!" /></el-select
                ><span class="help"
                  >指定门票后直接进入选票页；未选择则进入门票列表。</span
                ></el-form-item
              >
            </el-collapse-item></el-collapse
          >
        </el-form>
        <div class="home-actions"
          ><el-button v-hasPermi="['ticket:config:update']" :disabled="!dirty || busy" @click="save"
            >保存草稿</el-button
          ><el-button
            v-hasPermi="['ticket:config:update']"
            type="primary"
            :disabled="dirty || !state.hasDraftChanges || busy"
            @click="publish"
            >发布首页</el-button
          ><span class="help"
            >先保存草稿，再发布。已发布版本 {{ state.publishedVersion }}</span
          ></div
        >
      </div>
      <div class="preview-panel"
        ><div class="preview-heading"
          ><strong>手机预览</strong
          ><el-switch v-model="showPublished" active-text="已发布" inactive-text="编辑中" /></div
        ><div class="phone-preview"
          ><img
            :src="previewImage"
            :style="{ objectPosition: 'center ' + preview.imagePosition + '%' }"
            alt="首页主图"
            @error="previewImageFailed = true"
          /><div class="preview-shade"></div><span class="preview-capsule">•••　◎</span
          ><span v-if="preview.showTitle" class="preview-name">{{ preview.title }}</span
          ><div class="preview-action"
            ><span v-if="preview.showSubtitle">{{ preview.subtitle }}</span
            ><button>{{ preview.buttonText || '购买门票' }}　→</button></div
          ><div class="preview-tabs"
            ><span>首页</span><span>购票</span><span>客服</span><span>我的</span></div
          ></div
        ><p class="help">自动适配屏幕，边缘可能有少量裁切。</p></div
      >
    </template>
  </div>
</template>
<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { UploadImg } from '@/components/UploadFile'
import request from '@/config/axios'
import { getProducts } from '@/api/ticket'
const props = defineProps<{ channelId: number }>()
type Home = {
  bannerUrl: string
  title: string
  subtitle: string
  showTitle: boolean
  showSubtitle: boolean
  imagePosition: number
  motion: boolean
  buttonText: string
  targetProductId: number | null
}
type State = {
  draft: Home
  published: Home
  revision: number
  publishedVersion: number
  hasDraftChanges: boolean
}
const busy = ref(false),
  ready = ref(false),
  error = ref(''),
  showPublished = ref(false),
  previewImageFailed = ref(false)
const state = ref<State>({} as State),
  form = ref<Home>({} as Home),
  saved = ref(''),
  products = ref<Awaited<ReturnType<typeof getProducts>>>([])
const dirty = computed(() => JSON.stringify(form.value) !== saved.value)
const preview = computed(() => (showPublished.value ? state.value.published : form.value))
const previewImage = computed(() =>
  previewImageFailed.value || !preview.value.bannerUrl
    ? '/ticket-home-default.jpg'
    : preview.value.bannerUrl
)
watch(
  () => preview.value.bannerUrl,
  () => {
    previewImageFailed.value = false
  }
)
function accept(data: State) {
  state.value = data
  form.value = { ...data.draft }
  saved.value = JSON.stringify(form.value)
  ready.value = true
}
function setBanner(url: string) {
  form.value.bannerUrl = url
  form.value.imagePosition = 50
}
async function load() {
  busy.value = true
  error.value = ''
  try {
    const [data, tickets] = await Promise.all([
      request.get<State>({ url: '/ticket/home/get', params: { channelId: props.channelId } }),
      getProducts(props.channelId)
    ])
    accept(data)
    products.value = tickets
  } catch {
    error.value = '首页设置加载失败，请重试'
  } finally {
    busy.value = false
  }
}
async function save() {
  if (busy.value) return
  if (!form.value.buttonText.trim()) {
    ElMessage.warning('请填写购票按钮文字')
    return
  }
  busy.value = true
  error.value = ''
  try {
    accept(
      await request.post<State>({
        url: '/ticket/home/save',
        data: { channelId: props.channelId, revision: state.value.revision, config: form.value }
      })
    )
    ElMessage.success('草稿已保存，小程序首页尚未变更')
  } catch {
    error.value = '保存失败；若其他人已修改，请重新加载后再保存'
  } finally {
    busy.value = false
  }
}
async function publish() {
  if (busy.value || dirty.value) return
  busy.value = true
  error.value = ''
  try {
    accept(
      await request.post<State>({
        url: '/ticket/home/publish',
        data: { channelId: props.channelId, revision: state.value.revision }
      })
    )
    ElMessage.success('首页已发布，重新进入小程序首页即可查看')
  } catch {
    error.value = '发布失败，请检查门票是否已下架或配置已被其他人修改'
  } finally {
    busy.value = false
  }
}
onMounted(load)
</script>
<style scoped>
.home-settings {
  display: grid;
  grid-template-columns: minmax(360px, 1fr) 340px;
  gap: 24px;
  padding: 8px 0;
}
.home-image-field {
  display: flex;
  align-items: flex-start;
  gap: 20px;
  width: 100%;
}
.image-specs {
  padding-top: 8px;
  max-width: 260px;
  color: #829087;
  font-size: 13px;
  line-height: 1.7;
}
.image-specs strong {
  color: #244d40;
  font-size: 16px;
}
.image-specs p {
  margin: 8px 0;
}
.image-specs small {
  display: block;
  margin-top: 16px;
  font-size: 12px;
}
.home-image-field small {
  display: block;
}
.optional-settings {
  margin: 4px 0 18px;
}
.optional-settings :deep(.el-collapse-item__header) {
  color: #526c60;
  font-weight: 500;
}
.home-heading,
.preview-heading {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16px;
  margin-bottom: 20px;
}
.home-heading h2 {
  font-size: 21px;
  margin: 0 0 8px;
}
.home-heading p,
.help {
  font-size: 13px;
  color: #8a948d;
  line-height: 1.6;
}
.home-heading p {
  margin: 0;
}
.home-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
}
.home-actions .el-button {
  margin: 0;
}
.help {
  display: block;
  margin-left: 8px;
}
.preview-panel {
  position: sticky;
  top: 20px;
  align-self: start;
}
.phone-preview {
  height: 540px;
  width: 286px;
  position: relative;
  border: 7px solid #25392e;
  border-radius: 30px;
  overflow: hidden;
  background: #35090e;
  margin: auto;
}
.phone-preview > img {
  position: absolute;
  width: 100%;
  height: 100%;
  object-fit: cover;
}
.preview-shade {
  position: absolute;
  inset: 0;
  background: linear-gradient(180deg, #20090d33, transparent 25%, transparent 60%, #35090eb3);
}
.preview-capsule {
  position: absolute;
  right: 12px;
  top: 22px;
  border: 1px solid #ffffff99;
  border-radius: 18px;
  padding: 4px 12px;
  color: white;
  font-size: 12px;
}
.preview-name {
  position: absolute;
  left: 16px;
  top: 26px;
  color: #fff3dc;
  font-size: 15px;
  max-width: 160px;
  word-break: break-all;
}
.preview-action {
  position: absolute;
  bottom: 80px;
  left: 20px;
  right: 20px;
  color: #f4dfb3;
  text-align: center;
}
.preview-action > span {
  display: block;
  font-size: 13px;
  line-height: 1.6;
  margin-bottom: 16px;
  word-break: break-all;
}
.preview-action > button {
  width: 100%;
  border: 1px solid #ffe5a8;
  border-radius: 28px;
  background: #e9ca87;
  color: #4b1017;
  padding: 12px;
  font-size: 16px;
}
.preview-tabs {
  position: absolute;
  bottom: 0;
  left: 0;
  right: 0;
  height: 58px;
  background: #fffcf8;
  display: flex;
  justify-content: space-around;
  align-items: center;
  font-size: 12px;
  color: #aa9b88;
}
.preview-tabs span:first-child {
  color: #873b32;
}
@media (max-width: 1050px) {
  .home-settings {
    grid-template-columns: 1fr;
  }
  .preview-panel {
    position: static;
  }
}
</style>
