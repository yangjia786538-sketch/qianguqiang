<template>
  <section
    class="goods-editor"
    :class="{ 'simple-editor': simple }"
    v-loading="busy || sessionBusy"
  >
    <div v-if="!simple" class="editor-breadcrumb"
      ><button type="button" @click="close">门票商品</button><span>/</span
      ><span>{{ model.name || '添加门票商品' }}</span></div
    >
    <header class="editor-heading"
      ><h2
        ><span v-if="!simple" class="step-badge">{{ String(step + 1).padStart(2, '0') }}</span
        >{{ simple ? (model.id ? '编辑门票' : '新增门票') : steps[step] }}</h2
      ><div class="editor-tools"
        ><span v-if="simple && !model.id" class="editor-progress">{{ readyCount }}/3 项完成</span
        ><span class="edit-state" :class="{ dirty: changed }">{{
          changed ? '有未保存修改' : '尚无修改'
        }}</span
        ><el-button text :disabled="sessionOpen" @click="toggleEditingMode">{{
          simple ? '高级编辑' : '简洁编辑'
        }}</el-button
        ><el-button :icon="Close" text :disabled="busy || sessionBusy" @click="close"
          >返回列表</el-button
        ></div
      ></header
    >
    <div ref="editorBody" class="editor-body">
      <el-alert
        v-if="error"
        :title="error"
        type="error"
        :closable="false"
        show-icon
        class="editor-error"
        ><template #default
          ><el-button v-if="step !== 0" link type="primary" @click="go(0)"
            >返回商品资料</el-button
          ></template
        ></el-alert
      >
      <template v-if="simple || step === 0">
        <section class="editor-section basic-section">
          <div v-if="simple" class="simple-section-title"><h3>基本信息</h3></div>
          <div class="product-form-layout">
            <div class="cover-column"
              ><UploadImg
                v-model="model.coverUrl"
                width="100%"
                :height="simple ? '128px' : '310px'"
                optimize-image
                :image-max-edge="1200"
                ><template #empty><Picture /><span>上传封面</span></template
                ><template #tip>JPG / PNG · 5MB以内</template></UploadImg
              ><el-input
                v-if="!simple || advancedSettings"
                v-model="model.coverUrl"
                placeholder="或粘贴 HTTPS 图片地址"
                class="url-input"
            /></div>
            <el-form
              @submit.prevent
              label-width="86px"
              label-position="left"
              class="product-fields"
            >
              <el-form-item label="门票名称" required
                ><el-input
                  v-model="model.name"
                  maxlength="60"
                  show-word-limit
                  placeholder="例如：西安千古情演出票"
              /></el-form-item>
              <el-form-item v-if="!simple" label="类目"
                ><div class="category-select"
                  ><span class="category-badge">景区</span><span>/</span
                  ><span class="category-badge">演出门票</span></div
                ></el-form-item
              >
              <el-form-item v-if="!simple" label="规格"
                ><button type="button" class="field-summary spec-entry" @click="go(1)"
                  ><span>{{
                    rows.length ? `已设置 ${rows.length} 个组合` : '设置场次、区域与门票类别'
                  }}</span
                  ><b>编辑规格 ›</b></button
                ></el-form-item
              >
              <el-form-item v-if="!simple" label="价格"
                ><div class="field-summary">{{
                  rows.length ? `¥${priceRange} ～ ¥${maxPrice}` : '设置规格后自动汇总'
                }}</div></el-form-item
              >
              <el-form-item v-if="!simple" label="库存"
                ><div class="field-summary"
                  >{{ rows.length ? `基准库存合计 ${totalStock} 张` : '设置规格后自动汇总'
                  }}<span v-if="rows.length" class="summary-note">实际余票见价格日历</span></div
                ></el-form-item
              >
              <el-form-item label="已售展示">
                <el-input v-model="model.salesText" maxlength="12" clearable placeholder="300+ 或 1万+，留空不显示">
                  <template #prepend>已售</template>
                </el-input>
              </el-form-item>
              <el-form-item label="购票说明" required
                ><el-input
                  v-model="model.description"
                  type="textarea"
                  :rows="simple ? 3 : 5"
                  maxlength="2000"
                  show-word-limit
                  placeholder="请填写包含项目、购票要求、取票方式和入场须知。"
              /></el-form-item>
            </el-form>
          </div>
          <TicketMapFields
            class="goods-map-fields"
            v-model:map-url="model.mapUrl"
            v-model:seat-map-url="model.seatMapUrl"
          />
        </section>
      </template>
      <template v-if="simple || step === 1"
        ><section class="editor-section schedule-section"
          ><div v-if="simple" class="simple-section-title"><h3>售卖设置</h3></div
          ><div v-if="simple" class="simple-dates"
            ><label>{{ model.id ? '更新日期' : '可售日期' }}</label
            ><el-date-picker
              v-if="applySchedule"
              v-model="dateRange"
              type="daterange"
              value-format="YYYY-MM-DD"
              start-placeholder="开始日期"
              end-placeholder="结束日期"
              :disabled-date="disabledDate" /><span v-else class="muted"
              >保留已保存的日期、价格和库存</span
            ><el-switch
              v-if="model.id"
              v-model="applySchedule"
              active-text="调整排期"
              :disabled="sessionOpen"
              @change="setScheduleUpdate" /></div
          ><div v-if="simple && model.id && applySchedule" class="overwrite-note"
            ><el-checkbox v-model="overwrite">覆盖所选日期已有价格和库存</el-checkbox
            ><span>不勾选只新增排期。仅改价格时，保存后可在商品列表选择“同步场次价”。</span></div
          >
          <p v-if="!simple" class="page-description">选择规格值，自动生成可售组合</p>
          <div class="dimensions-table"
            ><div
              v-for="(d, i) in model.dimensions"
              v-show="!simple || d.name === '演出场次' || d.name === '区域位置' || advancedSettings"
              :key="d.name"
              class="dimension-row"
              ><div class="dimension-label"
                ><strong>{{ d.name }}</strong
                ><el-button
                  v-if="!simple && d.name !== '演出场次'"
                  link
                  class="remove-dimension"
                  @click="removeDimension(i)"
                  >移除</el-button
                ></div
              ><div class="value-chips"
                ><el-tag
                  v-for="v in d.values"
                  :key="v"
                  :closable="!sessionOpen"
                  effect="light"
                  size="large"
                  @close="removeValue(i, v)"
                  >{{ v }}</el-tag
                ><div
                  v-if="
                    d.name === '区域位置' && defaultAreas.some((area) => !d.values.includes(area))
                  "
                  class="default-area-options"
                  ><span>常用区域</span
                  ><el-button
                    v-for="area in defaultAreas"
                    :key="area"
                    size="small"
                    :type="d.values.includes(area) ? 'primary' : 'default'"
                    plain
                    :disabled="d.values.includes(area)"
                    @click="addDefaultArea(i, area)"
                    >{{ d.values.includes(area) ? '✓ ' : '+ ' }}{{ area }}</el-button
                  ><el-button size="small" link type="primary" @click="addDefaultAreas(i)"
                    >全部添加</el-button
                  ></div
                ><template v-if="simple"
                  ><el-button
                    v-if="d.name === '演出场次' && model.id && model.enabled"
                    link
                    type="primary"
                    :disabled="sessionOpen"
                    @click="openSessionInline()"
                    >＋ 添加</el-button
                  >
                  <template v-else
                    ><el-time-picker
                      v-if="d.name === '演出场次'"
                      v-model="inputs[i]"
                      format="HH:mm"
                      value-format="HH:mm"
                      placeholder="选择演出时间"
                      style="width: 150px"
                    />
                    <el-input
                      v-else
                      v-model="inputs[i]"
                      :placeholder="d.name === '演出场次' ? '选择演出时间' : '输入名称'"
                      maxlength="40"
                      style="width: 150px"
                      @keyup.enter="addValue(i)"
                    /><el-button plain @click="addValue(i)">{{
                      d.name === '演出场次' ? '＋ 添加' : '添加'
                    }}</el-button></template
                  ></template
                ><el-popover v-else trigger="click" width="260" placement="bottom-start"
                  ><template #reference><el-button plain :icon="Plus">添加</el-button></template
                  ><div class="add-value-popover"
                    ><span>添加{{ d.name }}</span
                    ><el-input
                      v-model="inputs[i]"
                      :placeholder="d.name === '演出场次' ? '例如 13:00' : '输入规格值'"
                      maxlength="40"
                      @keyup.enter="addValue(i)"
                    /><el-button type="primary" @click="addValue(i)">确认添加</el-button></div
                  ></el-popover
                ></div
              ></div
            ></div
          >
          <el-popover
            v-if="!simple && model.dimensions.length < 4"
            trigger="click"
            width="300"
            placement="bottom-start"
            ><template #reference
              ><button type="button" class="add-spec-entry"
                ><Plus />添加规格项<ArrowDown /></button></template
            ><div class="add-value-popover"
              ><span>自定义规格项</span
              ><el-input
                v-model="dimensionName"
                placeholder="例如：票面票价"
                maxlength="20"
                @keyup.enter="addDimension"
              /><el-button type="primary" @click="addDimension">添加规格项</el-button></div
            ></el-popover
          >
          <div v-if="!simple" class="combination-banner"
            ><Grid /><strong
              >{{ model.dimensions.map((d) => `${d.values.length}个${d.name}`).join(' × ') }} =
              <b>{{ combinationCount }}</b> 个组合</strong
            ><span>最多200个组合</span></div
          >
        </section></template
      >
      <TicketSessionInline
        v-if="sessionOpen"
        ref="sessionRef"
        class="inline-session-section"
        :goods="model"
        :initial-time="sessionInitialTime"
        :initial-date="
          dateRange.length === 2 && dateRange[0] === dateRange[1] ? dateRange[0] : undefined
        "
        @busy="sessionBusy = $event"
        @close="sessionOpen = false"
        @saved="emit('saved')"
      />
      <template v-if="simple || step === 2"
        ><section v-show="!sessionOpen" class="editor-section pricing-section"
          ><div v-if="simple" class="simple-section-title"
            ><h3>票价与库存</h3> ><el-button link type="primary" @click="toggleAdvancedSettings">{{
              advancedSettings ? '收起设置' : '更多设置'
            }}</el-button></div
          >
          <div v-if="!simple || advancedSettings" class="date-toolbar"
            ><div v-if="!simple" class="date-control"
              ><label>售卖日期</label
              ><el-date-picker
                v-if="applySchedule"
                v-model="dateRange"
                type="daterange"
                start-placeholder="开始日期"
                end-placeholder="结束日期"
                value-format="YYYY-MM-DD"
                :disabled-date="disabledDate"
                style="width: 300px"
              /><span v-else class="muted">保留已保存排期</span></div
            ><div class="date-control"
              ><label>提前停售</label
              ><el-input-number
                v-model="cutoff"
                :disabled="!!model.id && !applySchedule"
                :min="0"
                :max="43200"
                :precision="0"
                controls-position="right"
                style="width: 130px"
              /><span class="muted">分钟</span></div
            ><el-switch
              v-if="model.id && !simple"
              v-model="applySchedule"
              active-text="更新指定日期的排期"
          /></div>
          <div v-if="!simple && model.id && applySchedule" class="overwrite-note"
            ><el-checkbox v-model="overwrite">覆盖所选日期已有排期的价格、库存和状态</el-checkbox
            ><span>只改价格可在保存后使用“同步场次价”，保留原库存和停售时间。</span></div
          >
          <div v-if="!simple && model.id && !applySchedule" class="schedule-guidance"
            ><InfoFilled /><div
              ><strong>已有排期保持原价与库存</strong
              ><p
                >要批量调整，请开启“更新指定日期的排期”，选择日期后勾选覆盖。只调整某一天，可打开“日期差异设置”。</p
              ></div
            ><el-button type="primary" plain @click="applySchedule = true"
              >设置更新日期</el-button
            ></div
          >
          <div v-if="simple && !model.id" class="simple-ticket-entry"
            ><span>票种</span
            ><el-tag
              v-for="value in model.dimensions.find((d) => d.name === '门票类别')?.values || []"
              :key="value"
              closable
              @close="
                removeValue(
                  model.dimensions.findIndex((d) => d.name === '门票类别'),
                  value
                )
              "
              >{{ value }}</el-tag
            ><el-input
              v-model="quickTicketName"
              placeholder="例如：成人票、儿童票"
              maxlength="40"
              style="width: 180px"
              @keyup.enter="addQuickTicket"
            /><el-button @click="addQuickTicket">增加票种</el-button></div
          >
          <el-tabs
            v-model="priceTab"
            class="price-tabs"
            :class="{ 'single-price-tab': simple && !advancedSettings }"
            ><el-tab-pane label="票价与库存" name="prices"
              ><div v-if="model.id && !applySchedule" class="edit-scope-note"
                ><span v-if="priceOnly">保存票档价后可预览并选择要同步的场次。未确认前，场次价不变。</span>
                <template v-else>
                  <span>小程序按场次价售卖。只改票价可保留每天的库存和停售时间。</span>
                  <el-button type="primary" plain @click="priceOnly = true">只改票价</el-button>
                  <el-button link type="primary" @click="enablePriceUpdate">调整排期和库存</el-button>
                </template></div
              >
              <div class="pricing-workspace"
                ><div class="price-panel"
                  ><div class="area-pricing-heading"
                    ><h4>区域票价</h4><p>{{ !applySchedule ? '同区域同票种共用票档价' : model.id && !overwrite ? '只应用到新增场次' : '应用到所选日期的各场次' }}</p></div
                  >
                  <el-empty
                    v-if="!areaPriceGroups.length"
                    description="先添加场次、座位区域和票种，再填写区域价格"
                    :image-size="60"
                  />
                  <el-table v-else :data="areaPriceRows" class="price-matrix" max-height="350">
                    <el-table-column prop="area" label="区域" min-width="88" />
                    <el-table-column prop="label" label="票类" min-width="90" />
                    <el-table-column label="售价（元）" width="145"
                      ><template #default="{ row }">
                        <el-input-number
                          :model-value="row.price"
                          :disabled="!!model.id && !applySchedule && !priceOnly"
                          :min="0.01"
                          :max="1000000"
                          :precision="2"
                          :controls="false"
                          :placeholder="row.mixed ? '价格不同' : '填写售价'"
                          style="width: 116px"
                          @update:model-value="(value) => updateTicketGroup(row.key, 'yuan', value)"
                        /><small v-if="row.mixed" class="mixed-price-note">填写后统一价格</small>
                      </template></el-table-column
                    >
                  </el-table> </div
                ><div class="stock-panel"
                  ><div class="inventory-heading"><h4>场次库存</h4><p>按每天、每场分别计算</p></div>
                  <div class="inventory-batch"
                    ><span>统一设置库存</span
                    ><el-input-number
                      v-model="batchStock"
                      :min="0"
                      :max="10000000"
                      :precision="0"
                      :controls="false"
                      placeholder="每个票档张数"
                      :disabled="!!model.id && !applySchedule"
                    /><span>张 / 每天每场每票档</span
                    ><el-button
                      type="primary"
                      plain
                      :disabled="
                        batchStock == null || !rows.length || (!!model.id && !applySchedule)
                      "
                      @click="batch('stock')"
                      >{{ selected.length ? '应用到勾选票档' : '应用到全部可售票档' }}</el-button
                    ></div
                  >
                  <p class="table-note"
                    >{{
                      selected.length
                        ? `已勾选 ${selected.length} 个票档`
                        : `未勾选时应用到全部可售票档`
                    }}；保存后应用到所选日期的对应场次。各票档独立计算，不是共享总库存。</p
                  >
                  <el-table
                    :data="rows"
                    row-key="key"
                    class="sku-table"
                    max-height="350"
                    @selection-change="selectionChange"
                    ><el-table-column type="selection" width="42" /><el-table-column
                      v-for="(d, i) in model.dimensions"
                      :key="d.name"
                      :label="
                        d.name === '演出场次'
                          ? '场次'
                          : d.name === '区域位置'
                            ? '区域'
                            : d.name === '门票类别'
                              ? '票类'
                              : d.name
                      "
                      min-width="100"
                      ><template #default="{ row }">{{ row.values[i] }}</template></el-table-column
                    ><el-table-column label="每场库存" width="112"
                      ><template #default="{ row }"
                        ><el-input-number
                          v-model="row.stock"
                          :disabled="!!model.id && !applySchedule"
                          :min="0"
                          :max="10000000"
                          :precision="0"
                          :controls="false"
                          style="width: 90px" /></template></el-table-column
                    ><el-table-column label="状态" width="100"
                      ><template #default="{ row }"
                        ><el-switch
                          v-model="row.enabled"
                          inline-prompt
                          active-text="可售"
                          inactive-text="停售" /></template></el-table-column
                    ><el-table-column label="详情" width="80"
                      ><template #default="{ row }"
                        ><el-button link type="primary" @click="detailRow = row"
                          >票种设置</el-button
                        ></template
                      ></el-table-column
                    ></el-table
                  >
                  <p class="table-note"><InfoFilled />总库存包含已售和付款中占用。</p>
                </div></div
              ></el-tab-pane
            ><el-tab-pane v-if="!simple || advancedSettings" label="特殊日期设置" name="dates"
              ><div v-if="!model.id" class="date-empty"
                ><Calendar /><h3>先确认规格并保存商品</h3
                ><p>保存后可以分别设置节假日价格、某天库存或停售日期。</p
                ><el-button @click="go(0)">返回商品</el-button></div
              ><el-table v-else :data="rows"
                ><el-table-column label="规格组合"
                  ><template #default="{ row }">{{
                    row.values.join(' / ')
                  }}</template></el-table-column
                ><el-table-column label="日期价格与库存" width="180"
                  ><template #default="{ row }"
                    ><el-button v-if="row.id" link type="primary" @click="openCalendar(row)"
                      >打开价格日历</el-button
                    ><span v-else class="muted">新增组合，请先保存</span></template
                  ></el-table-column
                ></el-table
              ></el-tab-pane
            ></el-tabs
          >
        </section></template
      >
      <template v-if="!simple && step === 3">
        <div class="preview-grid"
          ><div class="product-preview"
            ><div class="preview-product"
              ><el-image v-if="model.coverUrl" :src="model.coverUrl" fit="cover" /><div
                v-else
                class="preview-cover-empty"
                ><Picture /></div
              ><div
                ><h3>{{ model.name }}</h3
                ><strong>¥{{ priceRange }}<small>起</small></strong><span v-if="model.salesText?.trim()" class="preview-sales">已售 {{ model.salesText.trim() }}</span></div
              ></div
            ><div class="preview-date"
              ><label>选择日期</label
              ><el-date-picker
                v-if="dateRange?.length === 2"
                v-model="previewDate"
                type="date"
                value-format="YYYY-MM-DD"
                :disabled-date="disabledPreviewDate"
                style="width: 180px"
              /><span v-else class="muted">以已保存的价格日历为准</span></div
            ><div v-for="d in model.dimensions" :key="d.name" class="preview-dimension"
              ><label>{{
                d.name === '演出场次'
                  ? '选择场次'
                  : d.name === '区域位置'
                    ? '选择区域'
                    : d.name === '门票类别'
                      ? '选择票类'
                      : d.name
              }}</label
              ><div
                ><button
                  type="button"
                  v-for="v in d.values"
                  :key="v"
                  :class="{ chosen: previewSelection[d.name] === v }"
                  @click="previewSelection[d.name] = v"
                  >{{ v }}</button
                ></div
              ></div
            ><div class="preview-selected">{{
              previewVariant
                ? previewVariant.enabled
                  ? '所选规格 ¥' + Number(previewVariant.yuan).toFixed(2)
                  : '该规格暂停售卖'
                : '请选择完整规格'
            }}</div
            ><el-collapse class="preview-description"
              ><el-collapse-item title="购票说明" name="description"
                ><p>{{ model.description }}</p></el-collapse-item
              ></el-collapse
            ></div
          ><aside class="publish-check"
            ><h4>上架检查</h4
            ><div v-for="check in checks" :key="check.label" :class="{ passed: check.ok }"
              ><CircleCheck v-if="check.ok" /><Warning v-else /><span>{{ check.label }}</span></div
            ><p>提交时将再次检查每个启用组合的可售日期和余票。</p></aside
          ></div
        >
      </template>
    </div>
    <footer class="editor-footer"
      ><div class="footer-hint"
        ><InfoFilled /><span>{{
          simple
            ? model.id
              ? '保存后生效，历史订单不变'
              : '保存草稿或直接上架'
            : step === 0
              ? '价格与库存由规格组合自动汇总'
              : step === 1
                ? '添加规格后，继续设置组合价格与库存'
                : step === 2
                  ? '日期、场次分别管理库存；历史订单价格保持不变'
                  : '确认商品与购买须知后上架'
        }}</span></div
      ><div class="footer-actions"
        ><template v-if="simple"
          ><el-button
            v-hasPermi="['ticket:config:update']"
            :type="model.enabled ? 'primary' : 'default'"
            :disabled="busy || sessionBusy"
            @click="save(model.enabled)"
            >{{ sessionOpen ? '保存并添加' : priceOnly && !applySchedule ? '保存并预览场次价' : model.enabled ? '保存修改' : '保存草稿' }}</el-button
          ><el-button
            v-if="!model.enabled"
            v-hasPermi="['ticket:config:update']"
            type="primary"
            :loading="busy"
            @click="reviewPublish"
            >确认上架</el-button
          ></template
        ><template v-else-if="step === 0"
          ><el-button
            v-hasPermi="['ticket:config:update']"
            :disabled="busy"
            @click="save(model.enabled)"
            >{{ priceOnly && !applySchedule ? '保存并预览场次价' : model.enabled ? '保存修改' : '保存草稿' }}</el-button
          ><el-button type="primary" :disabled="busy" @click="go(3)">{{
            model.enabled ? '上架预览' : '立即上架'
          }}</el-button></template
        ><template v-else-if="step === 1"
          ><el-button @click="go(0)">返回商品</el-button
          ><el-button type="primary" @click="go(2)">下一步：价格库存</el-button></template
        ><template v-else-if="step === 2"
          ><el-button @click="go(1)">上一步</el-button
          ><el-button type="primary" @click="confirmSpecs">确认规格</el-button></template
        ><template v-else
          ><el-button @click="go(0)">返回修改</el-button
          ><el-button
            v-hasPermi="['ticket:config:update']"
            type="primary"
            :loading="busy"
            @click="save(true)"
            >{{ model.enabled ? '保存并保持上架' : '确认上架' }}</el-button
          ></template
        ></div
      ></footer
    >
  </section>
  <el-dialog
    :model-value="!!detailRow"
    title="票种详情"
    width="480px"
    append-to-body
    @close="detailRow = undefined"
    ><el-form v-if="detailRow" label-position="top"
      ><p>{{ detailRow.values.join(' / ') }}</p
      ><el-form-item label="优待条件及凭证要求"
        ><el-input
          v-model="detailRow.eligibility"
          type="textarea"
          :rows="3"
          maxlength="2000" /></el-form-item></el-form
    ><template #footer
      ><el-button type="primary" @click="detailRow = undefined">完成</el-button></template
    ></el-dialog
  >
  <TicketSchedulePanel
    v-if="calendarProduct"
    :product="calendarProduct"
    :fixed-time="
      calendarProduct.sessionLabel.split(' / ')[
        model.dimensions.findIndex((d) => d.name === '演出场次')
      ]
    "
    @close="calendarProduct = undefined"
  />
</template>
<script setup lang="ts">
import { computed, nextTick, reactive, ref, watch } from 'vue'
import {
  ArrowDown,
  Calendar,
  InfoFilled,
  Close,
  Picture,
  Plus,
  Grid,
  CircleCheck,
  Warning
} from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { UploadImg } from '@/components/UploadFile'
import * as api from '@/api/ticket'
import TicketSchedulePanel from './TicketSchedulePanel.vue'
import TicketMapFields from './TicketMapFields.vue'
import TicketSessionInline from './TicketSessionInline.vue'
import { reconcileVariants } from './goods-specs'
const props = defineProps<{ goods: api.Goods; initialStep: number }>()
const emit = defineEmits<{ close: []; saved: [syncGoodsId?: number] }>()
const priceOnly = ref(false)
const model = reactive<api.Goods>({
  mapUrl: '',
  seatMapUrl: '',
  ...JSON.parse(JSON.stringify(props.goods)),
  salesText: props.goods.salesText || ''
})
const step = ref(props.initialStep),
  busy = ref(false),
  error = ref(''),
  inputs = ref<string[]>([]),
  dimensionName = ref('')
const simple = ref(props.initialStep !== 3)
const sessionOpen = ref(false),
  sessionBusy = ref(false),
  sessionInitialTime = ref('')
const sessionRef = ref<InstanceType<typeof TicketSessionInline>>()
const defaultAreas = ['贵宾区', '尊宾区', '至尊区', '豪华区']
function addDefaultArea(index: number, area: string) {
  if (model.dimensions[index]?.values.includes(area)) return
  inputs.value[index] = area
  addValue(index)
}
function addDefaultAreas(index: number) {
  for (const area of defaultAreas) addDefaultArea(index, area)
}
const advancedSettings = ref(false)
function toggleEditingMode() {
  simple.value = !simple.value
  step.value = 0
}
const steps = ['编辑商品', '设置规格', '价格与库存', '预览并上架']
const editorBody = ref<HTMLElement>()
const priceTab = ref('prices'),
  previewDate = ref('')
const maxPrice = computed(() =>
  rows.value.some((r) => r.enabled)
    ? Math.max(...rows.value.filter((r) => r.enabled).map((r) => r.yuan || 0)).toFixed(2)
    : '0.00'
)
const totalStock = computed(() =>
  rows.value.filter((r) => r.enabled).reduce((n, r) => n + (r.stock || 0), 0)
)
watch([step, error], async () => {
  await nextTick()
  editorBody.value?.scrollIntoView({ block: 'start', behavior: 'smooth' })
})
type Row = api.GoodsVariant & { key: string; yuan: number }
const rows = ref<Row[]>(
  model.variants.map((v) => ({ ...v, key: JSON.stringify(v.values), yuan: v.price / 100 }))
)
const selected = ref<Row[]>([]),
  detailRow = ref<Row>(),
  calendarProduct = ref<api.Product>()
const batchPrice = ref<number>(),
  batchStock = ref<number>(),
  dateRange = ref<string[]>([]),
  cutoff = ref(120),
  applySchedule = ref(!model.id),
  overwrite = ref(false)
const previewSelection = reactive<Record<string, string>>({})
const combinationCount = computed(() =>
  model.dimensions.reduce((count, d) => count * d.values.length, 1)
)
const priceRange = computed(() => {
  const live = rows.value.filter((r) => r.enabled)
  return live.length ? Math.min(...live.map((r) => r.yuan || 0)).toFixed(2) : '0.00'
})
const previewVariant = computed(() =>
  rows.value.find((r) => r.values.every((v, i) => previewSelection[model.dimensions[i].name] === v))
)
const checks = computed(() => [
  { label: '商品名称与购票说明完整', ok: !!model.name.trim() && !!model.description.trim() },
  {
    label: '规格组合已设置价格和库存',
    ok:
      rows.value.length > 0 &&
      rows.value.every((r) => r.yuan > 0 && Number.isInteger(r.stock) && r.stock >= 0)
  },
  { label: '至少一个规格开放售卖', ok: rows.value.some((r) => r.enabled) },
  { label: '已设置售卖日期', ok: applySchedule.value ? dateRange.value?.length === 2 : !!model.id }
])
for (const d of model.dimensions) if (d.values.length) previewSelection[d.name] = d.values[0]
const original = JSON.stringify(model)
const originalRows = JSON.stringify(rows.value)
const originalDimensions = JSON.stringify(model.dimensions)
const snapshot = () =>
  JSON.stringify({
    model,
    rows: rows.value,
    dateRange: dateRange.value,
    cutoff: cutoff.value,
    applySchedule: applySchedule.value,
    overwrite: overwrite.value
  })
const initialSnapshot = snapshot()
const changed = computed(() => snapshot() !== initialSnapshot)
const variantCache = new Map(rows.value.map((row) => [row.key, row]))
watch(
  () => model.dimensions,
  () => {
    if (combinationCount.value <= 200) {
      for (const row of rows.value) variantCache.set(row.key, row)
      rows.value = reconcileVariants(model.dimensions, [...variantCache.values()]) as Row[]
      if (!model.id && simple.value)
        for (const row of rows.value) {
          if (variantCache.has(row.key)) continue
          const prior = [...variantCache.values()].find((old) => groupKey(old) === groupKey(row))
          row.yuan = prior?.yuan || 0
          row.stock = prior?.stock || 0
        }
      selected.value = []
    }
  },
  { deep: true }
)
const quickTicketName = ref('')
const groupKey = (row: Row) =>
  JSON.stringify(row.values.filter((_, i) => model.dimensions[i]?.name !== '演出场次'))
const ticketRows = computed(() => {
  const groups = new Map<string, { key: string; label: string; first: Row }>()
  for (const row of rows.value) {
    const key = groupKey(row)
    if (!groups.has(key))
      groups.set(key, {
        key,
        label:
          row.values
            .filter((value, i) => model.dimensions[i]?.name !== '演出场次' && value !== '通用席')
            .join(' · ') || '普通票',
        first: row
      })
  }
  return [...groups.values()]
})
const areaPriceGroups = computed(() => {
  const areaIndex = model.dimensions.findIndex((d) => d.name === '区域位置')
  const groups = new Map<
    string,
    {
      name: string
      tickets: { key: string; label: string; price: number | undefined; mixed: boolean }[]
    }
  >()
  for (const ticket of ticketRows.value) {
    const members = rows.value.filter((row) => groupKey(row) === ticket.key)
    const name = areaIndex >= 0 ? ticket.first.values[areaIndex] : '通用区域'
    if (!groups.has(name)) groups.set(name, { name, tickets: [] })
    const mixed = members.some((row) => row.yuan !== ticket.first.yuan)
    const label =
      ticket.first.values
        .filter((_, i) => i !== areaIndex && model.dimensions[i]?.name !== '演出场次')
        .join(' · ') || '门票'
    groups.get(name)!.tickets.push({
      key: ticket.key,
      label,
      price: mixed || !ticket.first.yuan ? undefined : ticket.first.yuan,
      mixed
    })
  }
  return [...groups.values()]
})
const areaPriceRows = computed(() =>
  areaPriceGroups.value.flatMap((area) =>
    area.tickets.map((ticket) => ({ ...ticket, area: area.name }))
  )
)
function toggleAdvancedSettings() {
  advancedSettings.value = !advancedSettings.value
  if (!advancedSettings.value) priceTab.value = 'prices'
}
const uniformTicketSettings = computed(() =>
  ticketRows.value.every((group) => {
    const key = (row: Row) =>
      JSON.stringify([
        row.yuan,
        row.stock,
        row.enabled,
        row.unit,
        row.adultCount,
        row.discountCount,
        row.eligibility
      ])
    return rows.value
      .filter((row) => groupKey(row) === group.key)
      .every((row) => key(row) === key(group.first))
  })
)
function setScheduleUpdate(value: string | number | boolean) {
  priceOnly.value = false
  applySchedule.value = !!value
  if (simple.value && model.id) overwrite.value = !!value
}
function enablePriceUpdate() {
  applySchedule.value = true
  overwrite.value = true
}
function updateTicketGroup(key: string, field: 'yuan' | 'stock', value: number | undefined) {
  if (model.id && !applySchedule.value && !(priceOnly.value && field === 'yuan')) {
    ElMessage.warning('请先选择改价生效日期')
    return
  }
  for (const row of rows.value) if (groupKey(row) === key) row[field] = value ?? 0
}
function addQuickTicket() {
  const index = model.dimensions.findIndex((d) => d.name === '门票类别')
  if (index < 0) return
  inputs.value[index] = quickTicketName.value
  addValue(index)
  if (!inputs.value[index]) quickTicketName.value = ''
}
const readyCount = computed(
  () =>
    Number(!!model.name.trim() && !!model.description.trim()) +
    Number(
      (model.id && !applySchedule.value) ||
        (dateRange.value?.length === 2 &&
          model.dimensions.some((d) => d.name === '演出场次' && d.values.length))
    ) +
    Number(rows.value.length > 0 && rows.value.every((r) => r.yuan > 0 && r.stock > 0))
)
const publishSummary = computed(() => {
  if (model.id && !applySchedule.value)
    return '本次只修改门票资料。已有场次的售价和库存保持原样，如需改价，请在商品列表选择“同步场次价”。'

  const dates = applySchedule.value
    ? dateRange.value?.length === 2
      ? dateRange.value.join(' 至 ')
      : '请选择可售日期'
    : '沿用已保存日期'
  const times =
    model.dimensions.find((d) => d.name === '演出场次')?.values.join('、') || '请添加演出时间'
  const live =
    model.id || !uniformTicketSettings.value
      ? rows.value.filter((r) => r.enabled).map((r) => ({ label: r.values.join(' / '), first: r }))
      : ticketRows.value.filter((g) => g.first.enabled)
  return `${dates}，每天 ${times}；${live.length ? live.map((g) => `${g.label}${g.first.yuan > 0 ? ' ¥' + g.first.yuan : '待填价格'}，每场${g.first.stock || 0}张`).join('；') : '请添加票种并填写价格张数'}`
})
async function reviewPublish() {
  error.value = validate(3)
  if (!error.value && applySchedule.value && dateRange.value?.length !== 2)
    error.value = '请选择门票可以使用的日期'
  if (
    !error.value &&
    (!rows.value.some((r) => r.enabled) || rows.value.some((r) => r.enabled && r.stock <= 0))
  )
    error.value = '请为每种在售门票填写大于0的可售张数，暂不售卖的票种请先移除'
  if (error.value) return
  try {
    await ElMessageBox.confirm(publishSummary.value, '确认这些门票可以开卖？', {
      confirmButtonText: '确认上架',
      cancelButtonText: '再检查一下',
      type: 'info'
    })
  } catch {
    return
  }
  await save(true)
}
function disabledDate(date: Date) {
  const today = new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Shanghai' }).format(new Date())
  const local = `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`
  return local < today || local > `${Number(today.slice(0, 4)) + 1}${today.slice(4)}`
}
function addValue(i: number) {
  const value = (inputs.value[i] || '').trim(),
    d = model.dimensions[i]
  if (!value) return
  if (model.id && model.enabled && d.name === '演出场次') {
    if (!/^([01]\d|2[0-3]):[0-5]\d$/.test(value)) {
      ElMessage.warning('请输入 HH:mm 格式，例如 13:00')
      return
    }
    openSessionInline(value)
    return
  }
  if (sessionOpen.value) {
    ElMessage.warning('请先保存或取消正在添加的时间')
    return
  }
  if (d.values.includes(value)) {
    ElMessage.warning('这个选项已经添加')
    return
  }
  if (d.values.length >= 20) {
    ElMessage.warning('每个规格项最多20个选项')
    return
  }
  if (d.name === '演出场次' && !/^([01]\d|2[0-3]):[0-5]\d$/.test(value)) {
    ElMessage.warning('请输入 HH:mm 格式，例如 13:00')
    return
  }
  const next = model.dimensions.map((item, j) =>
    j === i ? { ...item, values: [...item.values, value] } : item
  )
  if (next.reduce((n, d) => n * d.values.length, 1) > 200) {
    ElMessage.warning('最多支持200个组合，请减少规格选项')
    return
  }
  d.values.push(value)
  inputs.value[i] = ''
}
function openSessionInline(time = '') {
  if (sessionOpen.value) return
  if (
    applySchedule.value ||
    JSON.stringify(rows.value) !== originalRows ||
    JSON.stringify(model.dimensions) !== originalDimensions
  ) {
    ElMessage.warning('请先保存票价、库存或规格调整，再添加时间')
    return
  }
  simple.value = true
  step.value = 0
  sessionInitialTime.value = time
  sessionOpen.value = true
}
function removeValue(i: number, v: string) {
  model.dimensions[i].values = model.dimensions[i].values.filter((x) => x !== v)
}
async function removeDimension(i: number) {
  try {
    await ElMessageBox.confirm('移除规格项会重新生成组合，请重新检查价格和库存。', '移除规格项', {
      type: 'warning'
    })
    variantCache.clear()
    model.dimensions.splice(i, 1)
    inputs.value.splice(i, 1)
  } catch {}
}
function addDimension() {
  const name = dimensionName.value.trim()
  if (!name) return
  if (model.dimensions.some((d) => d.name === name)) {
    ElMessage.warning('规格项名称已存在')
    return
  }
  model.dimensions.push({ name, values: [] })
  dimensionName.value = ''
}
function selectionChange(value: Row[]) {
  selected.value = value
}
function batch(kind: 'price' | 'stock') {
  if (model.id && !applySchedule.value) {
    ElMessage.warning('请先开启更新排期并选择日期')
    return
  }
  const value = kind === 'stock' ? batchStock.value : batchPrice.value
  if (
    value == null ||
    !Number.isFinite(value) ||
    (kind === 'stock' ? !Number.isInteger(value) || value < 0 || value > 10000000 : value <= 0)
  ) {
    ElMessage.warning(kind === 'stock' ? '请输入0至10000000之间的整数库存' : '请输入有效价格')
    return
  }
  const targets = selected.value.length
    ? selected.value.filter((row) => rows.value.includes(row))
    : rows.value.filter((row) => row.enabled)
  if (!targets.length) {
    ElMessage.warning('请先添加并启用票档')
    return
  }
  for (const row of targets) {
    if (kind === 'price') row.yuan = value
    else row.stock = value
  }
  ElMessage.success(`已设置 ${targets.length} 个票档，保存后生效`)
}

function validate(target: number, requireBasics = true) {
  const salesText = model.salesText?.trim() || ''
  if (salesText.length > 12 || (salesText && !/^[0-9]{1,9}(?:\.[0-9]{1,2})?万?\+?$/.test(salesText)))
    return '已售展示请填写数字，例如300+或1万+'
  for (const url of [model.mapUrl, model.seatMapUrl]) {
    if (
      url &&
      !/^(?:https:\/\/[^\s]+|http:\/\/(?:127\.0\.0\.1|localhost)(?::[0-9]{1,5})?\/admin-api\/infra\/file\/[0-9]+\/get\/[^\s]+)$/.test(
        url
      )
    )
      return '请上传有效的景区图或座位图'
  }
  if (requireBasics && target >= 1 && (!model.name.trim() || !model.description.trim()))
    return '请填写商品名称和购票说明'
  if (
    requireBasics &&
    target >= 1 &&
    model.coverUrl &&
    !/^(?:https:\/\/[^\s]+|http:\/\/(?:127\.0\.0\.1|localhost)(?::[0-9]{1,5})?\/admin-api\/infra\/file\/[0-9]+\/get\/[^\s]+)$/.test(
      model.coverUrl
    )
  )
    return '请上传图片或使用有效的 HTTPS 图片地址'
  if (
    target >= 2 &&
    (!model.dimensions.length ||
      model.dimensions.some((d) => !d.values.length) ||
      combinationCount.value > 200)
  )
    return simple.value
      ? '请添加演出时间和至少一种门票'
      : '请为每个规格项添加选项，组合总数不能超过200'
  if (
    target >= 3 &&
    rows.value.some((r) => !r.yuan || r.yuan < 0.01 || !Number.isInteger(r.stock) || r.stock < 0)
  )
    return simple.value ? '请给每种门票填好售价和每天每场张数' : '请为每个规格填写有效售价和库存'
  return ''
}
function confirmSpecs() {
  const message = validate(3, false)
  if (message) {
    error.value = message
    return
  }
  if (applySchedule.value && dateRange.value?.length !== 2) {
    error.value = '请选择售卖日期'
    return
  }
  if (
    dateRange.value?.length === 2 &&
    (new Date(dateRange.value[1]).getTime() - new Date(dateRange.value[0]).getTime()) / 86400000 >
      92
  ) {
    error.value = '每次最多配置连续93天'
    return
  }
  error.value = ''
  step.value = 0
}
function disabledPreviewDate(d: Date) {
  const value = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
  return value < dateRange.value[0] || value > dateRange.value[1]
}
function go(target: number) {
  const message = target === 0 ? '' : validate(target, target === 3)
  if (message) {
    error.value = message
    if (target === 3 && (!model.name.trim() || !model.description.trim())) step.value = 0
    return
  }
  if (
    target === 3 &&
    (rows.value.length === 0 || (applySchedule.value && dateRange.value?.length !== 2))
  ) {
    error.value = '请先设置规格、售卖日期和价格库存'
    step.value = rows.value.length ? 2 : 1
    return
  }
  if (target === 3) {
    for (const d of model.dimensions)
      if (!d.values.includes(previewSelection[d.name])) previewSelection[d.name] = d.values[0]
    previewDate.value = dateRange.value?.[0] || ''
  }
  error.value = ''
  step.value = target
}
async function close() {
  if (sessionBusy.value) return false
  if (busy.value) return false
  if (sessionOpen.value || changed.value || JSON.stringify(model) !== original) {
    try {
      await ElMessageBox.confirm('尚未保存的修改将丢失，确认离开？', '离开编辑', {
        confirmButtonText: '离开',
        cancelButtonText: '继续编辑',
        type: 'warning'
      })
    } catch {
      return false
    }
  }
  emit('close')
  return true
}
async function save(enabled: boolean) {
  if (sessionOpen.value) {
    await sessionRef.value?.save()
    return
  }
  if (busy.value) return
  if (!priceOnly.value || applySchedule.value) {
    for (const row of rows.value) {
      row.unit = '张'
      row.adultCount = row.discountCount > 0 ? 0 : 1
      row.discountCount = row.discountCount > 0 ? 1 : 0
    }
  }
  error.value =
    !model.name.trim() || !model.description.trim()
      ? '请填写商品名称和购票说明后保存'
      : validate(enabled || rows.value.length ? 3 : 1)
  if (error.value) return
  if (
    rows.value.some(
      (r) =>
        r.adultCount + r.discountCount < 1 ||
        r.adultCount + r.discountCount > 20 ||
        (r.discountCount > 0 && !r.eligibility.trim())
    )
  ) {
    error.value = '请在票种详情中检查人数和优待条件'
    step.value = 2
    return
  }
  if (enabled && applySchedule.value && dateRange.value?.length !== 2) {
    error.value = '请选择售卖日期'
    step.value = 2
    return
  }
  if (enabled && !rows.value.some((r) => r.enabled)) {
    error.value = '请至少启用一个规格'
    step.value = 2
    return
  }
  if (!enabled && model.enabled) {
    try {
      await ElMessageBox.confirm(
        '保存为草稿后，该商品及其规格将下架。已产生的订单仍可正常处理。',
        '保存草稿',
        { type: 'warning' }
      )
    } catch {
      return
    }
  }
  busy.value = true
  try {
    await api.saveGoods({
      ...model,
      name: model.name.trim(),
      salesText: model.salesText?.trim() || '',
      variants: rows.value.map(({ key, yuan, ...v }) => ({ ...v, price: Math.round(yuan * 100) })),
      startDate: dateRange.value?.[0] || '',
      endDate: dateRange.value?.[1] || '',
      cutoffMinutes: cutoff.value,
      applySchedule: applySchedule.value && dateRange.value?.length === 2 && rows.value.length > 0,
      overwrite: overwrite.value,
      enabled
    })
    if (priceOnly.value && !applySchedule.value) {
      ElMessage.success('已保存票档价，已有场次尚未改价')
      emit('saved', model.id)
    } else {
      ElMessage.success(enabled ? '已上架，游客现在可以在小程序购买' : '已保存待上架，小程序暂不展示')
      emit('saved')
    }
  } catch (e) {
    error.value = e instanceof Error ? e.message : '保存失败，请重试'
  } finally {
    busy.value = false
  }
}
function openCalendar(row: Row) {
  calendarProduct.value = {
    id: row.id,
    channelId: model.channelId,
    name: model.name + ' · ' + row.values.join(' / '),
    coverUrl: model.coverUrl,
    description: model.description,
    sessionLabel: row.values.join(' / '),
    price: Math.round(row.yuan * 100),
    stock: row.stock,
    scheduled: true,
    enabled: row.enabled,
    unit: '张'
  }
}
defineExpose({ close })
</script>
<style scoped lang="scss">
.preview-sales {
  margin-left: 12px;
  font-size: 12px;
  color: #86909c;
}

.goods-map-fields {
  margin-top: 16px;
  max-width: 620px;
}
.goods-editor {
  --el-color-primary: #17805c;
  --el-color-primary-light-9: #f3fcf9;
  --el-color-primary-light-7: #d7f3e9;
  background: #fff;
  border: 1px solid #e1f0ea;
  border-radius: 12px;
  box-shadow: 0 4px 20px #235e4805;
  overflow: clip;
  min-height: 650px;
  display: flex;
  flex-direction: column;
  color: #20332c;
}
.editor-breadcrumb {
  height: 42px;
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 0 28px;
  font-size: 12px;
  color: #7b9a8f;
  background: linear-gradient(90deg, #fcfefd, #f7fcfa);
  border-bottom: 1px solid #e9f5f1;
}
.editor-breadcrumb button {
  border: 0;
  background: none;
  padding: 0;
  color: #658a7c;
  cursor: pointer;
}
.editor-breadcrumb button:hover {
  color: #6cd3ad;
}
.editor-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 24px 28px 20px;
}
.editor-heading h2 {
  display: flex;
  align-items: center;
  gap: 12px;
  margin: 0;
  font-size: 23px;
  font-weight: 650;
  letter-spacing: -0.5px;
  color: #172c24;
}
.step-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 42px;
  height: 30px;
  font-size: 18px;
  font-weight: 500;
  letter-spacing: 0;
  border-radius: 7px;
  color: #fff;
  background: linear-gradient(135deg, #7ed9b8, #63d0a8);
  box-shadow: 0 3px 7px #6cd3ad25;
}
.editor-body {
  padding: 4px 28px 24px;
  flex: 1;
  min-height: 430px;
}
.editor-error {
  margin-bottom: 20px;
}
.product-form-layout {
  display: grid;
  grid-template-columns: 240px minmax(0, 1fr);
  gap: 28px;
  max-width: 1060px;
  margin: 6px auto 24px;
}
.cover-column {
  min-width: 0;
}
.url-input {
  margin-top: 12px;
}
.product-fields :deep(.el-form-item) {
  margin-bottom: 18px;
}
.product-fields :deep(.el-form-item__label) {
  color: #253831;
  font-weight: 550;
  font-size: 13px;
}
.product-fields :deep(.el-form-item__content) {
  min-width: 0;
}
.category-select {
  display: flex;
  align-items: center;
  gap: 14px;
  width: 100%;
  color: #98b0a7;
}
.category-select .el-select {
  flex: 1;
}
.field-summary {
  display: flex;
  align-items: center;
  width: 100%;
  min-height: 34px;
  border-radius: 6px;
  border: 1px solid #e3f0eb;
  background: #f6fcfa;
  padding: 4px 12px;
  font-size: 13px;
  color: #28473c;
  box-sizing: border-box;
  text-align: left;
}
.spec-entry {
  justify-content: space-between;
  cursor: pointer;
  gap: 10px;
}
.spec-entry b {
  color: #6cd3ad;
  font-size: 12px;
  font-weight: 550;
  white-space: nowrap;
}
.summary-note {
  margin-left: auto;
  color: #94b3a8;
  font-size: 11px;
}
.page-description {
  color: #6d7789;
  font-size: 13px;
  margin: 0 0 20px;
  line-height: 1.8;
}
.dimensions-table {
  border: 1px solid #e0f0ea;
  border-radius: 9px;
  overflow: hidden;
}
.dimension-row {
  display: flex;
  align-items: flex-start;
  gap: 24px;
  padding: 20px 22px;
  min-height: 76px;
  box-sizing: border-box;
  border-bottom: 1px solid #edf5f2;
}
.dimension-row:last-child {
  border-bottom: 0;
}
.dimension-label {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 4px;
  min-width: 88px;
  padding-top: 7px;
}
.dimension-label strong {
  font-size: 13px;
  font-weight: 600;
  color: #284238;
}
.remove-dimension {
  font-size: 11px;
  color: #9bb5ab;
}
.value-chips {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
  flex: 1;
  min-width: 0;
}
.value-chips :deep(.el-tag) {
  --el-tag-bg-color: #f2fbf8;
  --el-tag-border-color: #dff5ed;
  --el-tag-text-color: #6cd3ad;
  border-radius: 6px;
  font-size: 13px;
  padding: 0 13px;
  height: 34px;
}
.value-chips .el-button {
  color: #6cd3ad;
  border-color: #d7f3e9;
  height: 34px;
}
.add-value-popover {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 4px;
}
.add-value-popover > span {
  color: #668a7d;
  font-size: 12px;
  line-height: 1.7;
}
.add-spec-entry {
  width: 100%;
  display: flex;
  gap: 10px;
  align-items: center;
  padding: 13px 16px;
  margin-top: 16px;
  background: white;
  border: 1px solid #e0f0ea;
  border-radius: 7px;
  cursor: pointer;
  color: #34574a;
  font-size: 13px;
}
.add-spec-entry svg {
  width: 15px;
}
.add-spec-entry svg:last-child {
  margin-left: auto;
  color: #85a79b;
}
.combination-banner {
  display: flex;
  align-items: center;
  gap: 14px;
  background: linear-gradient(90deg, #f3fcf9, #edfaf5);
  border: 1px solid #eaf9f3;
  border-radius: 8px;
  padding: 16px 20px;
  margin-top: 22px;
  color: #275f4a;
}
.combination-banner > svg {
  width: 24px;
  color: #6cd3ad;
  flex-shrink: 0;
}
.combination-banner strong {
  font-size: 14px;
  line-height: 1.8;
  font-weight: 550;
}
.combination-banner strong b {
  color: #6cd3ad;
  font-size: 18px;
}
.combination-banner > span {
  margin-left: auto;
  font-size: 11px;
  color: #8bafa2;
  white-space: nowrap;
}
.date-toolbar {
  display: flex;
  align-items: center;
  gap: 24px;
  flex-wrap: wrap;
  margin: 0 0 16px;
}
.date-control {
  display: flex;
  align-items: center;
  gap: 12px;
}
.date-control label {
  font-size: 13px;
  font-weight: 550;
  color: #304c42;
  white-space: nowrap;
}
.muted {
  font-size: 12px;
  color: #87a79b;
  line-height: 1.8;
}
.overwrite-note {
  display: flex;
  align-items: center;
  gap: 18px;
  margin-bottom: 12px;
}
.overwrite-note > span {
  font-size: 11px;
  color: #8caca0;
}
.price-tabs :deep(.el-tabs__nav-wrap:after) {
  height: 1px;
  background: #e4f1ec;
}
.price-tabs :deep(.el-tabs__item) {
  font-size: 13px;
}
.batch-toolbar {
  display: flex;
  gap: 12px;
  align-items: center;
  margin: 4px 0 16px;
}
.batch-toolbar .el-button {
  margin: 0;
  color: #6cd3ad;
  border-color: #d7f3e9;
}
.batch-toolbar > span {
  margin-left: auto;
  color: #8dada1;
  font-size: 12px;
}
.sku-table {
  border: 1px solid #e2f2ec;
  border-radius: 8px;
  overflow: hidden;
}
.sku-table :deep(th.el-table__cell) {
  background: #f4fbf8;
  color: #52786a;
  font-weight: 550;
  height: 44px;
}
.sku-table :deep(td.el-table__cell) {
  height: 52px;
}
.sku-table :deep(.el-input__wrapper) {
  box-shadow: 0 0 0 1px #e5f3ee inset;
  background: #fff;
}
.table-note {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
  color: #8baa9f;
  line-height: 1.8;
  margin: 18px 0 0;
}
.table-note svg {
  width: 15px;
  flex-shrink: 0;
}
.date-empty {
  text-align: center;
  padding: 52px 20px;
  color: #7ca697;
}
.date-empty > svg {
  width: 35px;
  color: #88dcbd;
}
.date-empty h3 {
  font-size: 16px;
  font-weight: 500;
  color: #476d5f;
}
.date-empty p {
  font-size: 12px;
  line-height: 1.8;
}
.preview-grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 260px;
  gap: 24px;
}
.product-preview,
.publish-check {
  border: 1px solid #e0f0ea;
  border-radius: 10px;
  padding: 24px;
}
.preview-product {
  display: flex;
  gap: 18px;
  align-items: center;
  padding-bottom: 22px;
  border-bottom: 1px solid #e8f4f0;
}
.preview-product .el-image,
.preview-cover-empty {
  width: 108px;
  height: 115px;
  border-radius: 8px;
  flex-shrink: 0;
}
.preview-cover-empty {
  display: grid;
  place-items: center;
  background: #f0fbf7;
  color: #84bea9;
}
.preview-cover-empty svg {
  width: 28px;
}
.preview-product h3 {
  font-size: 17px;
  font-weight: 550;
  line-height: 1.6;
  margin: 0 0 14px;
  color: #223e34;
}
.preview-product strong {
  font-size: 27px;
  font-weight: 600;
  color: #eb5142;
}
.preview-product small {
  font-size: 13px;
  margin-left: 4px;
}
.preview-date,
.preview-dimension {
  display: flex;
  align-items: flex-start;
  gap: 18px;
  margin-top: 20px;
}
.preview-date label,
.preview-dimension label {
  font-size: 13px;
  color: #4b6a5f;
  min-width: 66px;
  line-height: 32px;
}
.preview-dimension > div {
  display: flex;
  flex-wrap: wrap;
  gap: 9px;
}
.preview-dimension button {
  border: 1px solid #dfefe9;
  border-radius: 6px;
  padding: 7px 16px;
  background: white;
  color: #4a7163;
  font-size: 13px;
  cursor: pointer;
  transition: all 0.15s;
}
.preview-dimension .chosen {
  border-color: #6cd3ad;
  background: #f7fdfb;
  color: #6cd3ad;
  box-shadow: 0 0 0 1px #6cd3ad12;
}
.preview-selected {
  margin: 22px 0 0 84px;
  font-size: 13px;
  color: #6cd3ad;
}
.preview-description {
  margin-top: 24px;
  border-bottom: 0;
}
.preview-description :deep(.el-collapse-item__header) {
  font-size: 12px;
  color: #739b8c;
  font-weight: 400;
}
.preview-description p {
  white-space: pre-wrap;
  color: #7ea194;
  font-size: 12px;
  line-height: 1.9;
}
.publish-check {
  align-self: start;
  padding: 0 20px 16px;
  background: linear-gradient(#fcfefd, #fff);
}
.publish-check h4 {
  font-size: 15px;
  font-weight: 600;
  border-bottom: 1px solid #e9f4f0;
  margin: 0 -20px 22px;
  padding: 17px 20px;
  color: #2b483d;
}
.publish-check > div {
  display: flex;
  align-items: center;
  gap: 12px;
  margin: 20px 0;
  font-size: 13px;
  color: #b49054;
}
.publish-check svg {
  width: 21px;
  flex-shrink: 0;
}
.publish-check .passed {
  color: #355348;
}
.publish-check .passed svg {
  color: #4fb471;
}
.publish-check p {
  font-size: 11px;
  line-height: 1.9;
  color: #97b3a9;
  margin-top: 24px;
}
.editor-footer {
  border-top: 1px solid #edf6f3;
  margin-top: auto;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20px;
  padding: 20px 28px 24px;
  background: #fff;
}
.footer-hint {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 11px;
  color: #89ab9f;
  line-height: 1.8;
}
.footer-hint svg {
  width: 15px;
  flex-shrink: 0;
}
.footer-actions {
  display: flex;
  gap: 12px;
  flex-shrink: 0;
}
.footer-actions .el-button {
  min-width: 110px;
  height: 36px;
  border-radius: 6px;
  margin: 0;
}
.footer-actions .el-button--primary {
  box-shadow: 0 3px 8px #6cd3ad1a;
}
.goods-editor :deep(.el-input__wrapper),
.goods-editor :deep(.el-textarea__inner) {
  border-radius: 6px;
}
.goods-editor :deep(.el-textarea__inner) {
  line-height: 1.9;
  font-size: 12px;
}
.goods-editor :deep(.upload-box) {
  border-radius: 9px;
}
@media (min-width: 1500px) {
  .product-form-layout {
    grid-template-columns: 270px minmax(0, 1fr);
    gap: 36px;
  }
  .editor-body {
    padding: 8px 36px 30px;
  }
  .editor-heading {
    padding: 28px 36px;
  }
  .editor-footer {
    padding: 22px 36px 28px;
  }
}
@media (max-width: 1000px) {
  .product-form-layout {
    grid-template-columns: 180px minmax(0, 1fr);
    gap: 20px;
  }
  .editor-body {
    padding: 0 20px 20px;
  }
  .editor-heading,
  .editor-footer {
    padding-left: 20px;
    padding-right: 20px;
  }
  .preview-grid {
    grid-template-columns: 1fr 220px;
  }
  .dimension-row {
    gap: 10px;
    padding: 16px;
  }
  .combination-banner > span {
    display: none;
  }
}
@media (max-width: 760px) {
  .product-form-layout,
  .preview-grid {
    grid-template-columns: 1fr;
  }
  .cover-column {
    max-width: 220px;
  }
  .editor-heading h2 {
    font-size: 19px;
  }
  .dimension-row {
    flex-direction: column;
  }
  .dimension-label {
    flex-direction: row;
    align-items: center;
    padding: 0;
  }
  .editor-footer {
    flex-wrap: wrap;
  }
  .footer-actions {
    margin-left: auto;
  }
  .footer-hint {
    width: 100%;
  }
  .date-toolbar {
    gap: 14px;
  }
  .batch-toolbar {
    flex-wrap: wrap;
  }
  .category-select {
    gap: 8px;
  }
  .combination-banner strong {
    font-size: 12px;
  }
  .preview-date,
  .preview-dimension {
    gap: 10px;
  }
}

.editor-tools {
  display: flex;
  align-items: center;
  gap: 14px;
}
.edit-state {
  font-size: 11px;
  color: #96b3a8;
  white-space: nowrap;
}
.edit-state.dirty {
  color: #a27d42;
}
.edit-state.dirty:before {
  content: '';
  display: inline-block;
  width: 5px;
  height: 5px;
  margin-right: 7px;
  border-radius: 50%;
  background: #c49b59;
}
.category-badge {
  font-size: 12px;
  color: #669282;
  background: #f4fbf8;
  border: 1px solid #e5f2ed;
  border-radius: 6px;
  padding: 0 14px;
  line-height: 30px;
}
.schedule-guidance {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 15px 16px;
  background: #f7fdfb;
  border: 1px solid #e8f8f2;
  border-radius: 8px;
  margin: 0 0 16px;
}
.schedule-guidance > svg {
  width: 18px;
  color: #6cc4a4;
  flex-shrink: 0;
}
.schedule-guidance > div {
  flex: 1;
}
.schedule-guidance strong {
  font-size: 12px;
  font-weight: 550;
  color: #528774;
}
.schedule-guidance p {
  font-size: 11px;
  line-height: 1.8;
  color: #8aaca0;
  margin: 5px 0 0;
}
.editor-body {
  scroll-margin-top: 110px;
}
.editor-footer {
  position: sticky;
  bottom: 0;
  z-index: 4;
  box-shadow: 0 -5px 20px #24504004;
}
.goods-editor button:focus-visible {
  outline: 2px solid #9de2c9;
  outline-offset: 3px;
}
@media (max-width: 760px) {
  .edit-state {
    display: none;
  }
  .schedule-guidance {
    flex-wrap: wrap;
  }
  .schedule-guidance .el-button {
    margin-left: auto;
  }
  .editor-footer {
    position: static;
  }
}
.simple-section-title {
  display: flex;
  align-items: center;
  gap: 12px;
  margin: 30px 0 16px;
}
.simple-section-title > span {
  display: grid;
  place-items: center;
  width: 26px;
  height: 26px;
  border-radius: 8px;
  background: #edf4ff;
  color: #3266f5;
  font-size: 13px;
  font-weight: 600;
}
.simple-section-title h3 {
  margin: 0;
  font-size: 17px;
  color: #23364d;
}
.simple-section-title p {
  margin: 0;
  font-size: 12px;
  color: #8b96a6;
}
.simple-section-title .el-button {
  margin-left: auto;
}
.simple-editor .product-form-layout {
  grid-template-columns: 165px minmax(0, 1fr);
  gap: 26px;
  padding: 24px;
  border: 1px solid #e9edf3;
  border-radius: 12px;
  background: white;
}
.simple-dates {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 16px;
  padding: 20px 24px;
  border: 1px solid #e9edf3;
  border-radius: 12px;
  background: white;
  margin-bottom: 16px;
}
.simple-dates > label {
  font-size: 13px;
  color: #4e6177;
  min-width: 76px;
}
.simple-editor .dimensions-table {
  border: 1px solid #e9edf3;
  border-radius: 12px;
}
.simple-editor .dimension-row {
  min-height: 66px;
}
.simple-editor .dimension-label {
  width: 100px;
}
.simple-editor .price-tabs {
  margin-top: 12px;
}
.simple-editor .editor-footer {
  background: #fff;
  border-top: 1px solid #e9edf3;
  padding: 18px 0;
}
@media (max-width: 900px) {
  .simple-section-title {
    flex-wrap: wrap;
  }
  .simple-section-title p {
    flex-basis: 100%;
    padding-left: 38px;
  }
  .simple-editor .product-form-layout {
    grid-template-columns: 1fr;
  }
}
.onboarding-note {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 20px 24px;
  margin: 4px 0 20px;
  background: #f2f7ff;
  border: 1px solid #e4edfc;
  border-radius: 12px;
}
.onboarding-note strong {
  font-size: 15px;
  color: #314e72;
  font-weight: 600;
}
.onboarding-note p {
  margin: 8px 0 0;
  font-size: 12px;
  color: #8092a8;
}
.onboarding-note > span {
  font-size: 12px;
  color: #6c85a4;
  background: #fff;
  padding: 7px 12px;
  border-radius: 20px;
}
.simple-ticket-entry {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  background: white;
  padding: 20px;
  border: 1px solid #e9edf3;
  border-bottom: 0;
  border-radius: 12px 12px 0 0;
}
.simple-ticket-entry > span {
  font-size: 13px;
  color: #61738a;
  margin-right: 10px;
}
.simple-price-table {
  border: 1px solid #e9edf3;
  border-radius: 0 0 12px 12px;
}
.plain-help {
  font-size: 12px;
  line-height: 1.8;
  color: #8c9aab;
  margin: 12px 2px 24px;
}
.publish-summary {
  padding: 20px 24px;
  margin: 24px 0 8px;
  border-radius: 12px;
  background: #f7faf8;
  border: 1px solid #e4eee7;
}
.publish-summary > span {
  display: block;
  color: #7e9787;
  font-size: 12px;
  margin-bottom: 10px;
}
.publish-summary strong {
  display: block;
  line-height: 1.9;
  font-weight: 500;
  font-size: 14px;
  color: #365746;
}
.publish-summary p {
  margin: 10px 0 0;
  color: #92a398;
  font-size: 12px;
}
.simple-editor .simple-section-title {
  margin-top: 34px;
}
.simple-editor .editor-body {
  max-width: 1100px;
  margin: auto;
}
.simple-editor .simple-section-title > span {
  border-radius: 50%;
}
.simple-editor .product-form-layout {
  box-shadow: none;
}
.edit-scope-note {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 14px 18px;
  background: #f6f8fc;
  border: 1px solid #e7ecf4;
  border-radius: 10px;
  margin-bottom: 14px;
  font-size: 12px;
  color: #7e8da1;
}
.simple-editor .sku-table,
.simple-price-table {
  --el-table-header-bg-color: #f7f9fc;
  --el-table-border-color: #edf0f5;
}
.simple-editor .product-fields :deep(.el-form-item__label) {
  font-weight: 500;
  color: #52647a;
}
.simple-editor .product-fields :deep(.el-textarea__inner) {
  line-height: 1.8;
}
.simple-editor :deep(.el-input-number) {
  border-radius: 8px;
}
.simple-editor .editor-heading h2 {
  font-size: 24px;
}
.simple-editor .editor-heading {
  padding-bottom: 18px;
  border-bottom: 1px solid #edf0f4;
}
.simple-editor .dimension-label {
  background: #fafbfd;
}
.simple-editor .value-chips {
  gap: 10px;
}
.simple-editor .footer-actions .el-button {
  min-width: 110px;
  border-radius: 8px;
}
.simple-editor .simple-section-title p {
  font-size: 12px;
  color: #96a0ae;
}
.area-pricing-heading,
.inventory-heading {
  margin: 20px 0 14px;
}
.area-pricing-heading h4,
.inventory-heading h4 {
  font-size: 15px;
  color: #324b62;
  margin: 0 0 8px;
}
.area-pricing-heading p,
.inventory-heading p {
  font-size: 12px;
  color: #8a98a9;
  margin: 0;
  line-height: 1.7;
}
.area-price-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(320px, 1fr));
  gap: 16px;
  margin: 16px 0 28px;
}
.area-price-card {
  background: white;
  border: 1px solid #e5ebf3;
  border-radius: 12px;
  overflow: hidden;
}
.area-price-card header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  background: #f7f9fc;
  border-bottom: 1px solid #edf1f6;
  padding: 15px 18px;
}
.area-price-card header strong {
  font-size: 14px;
  color: #375374;
}
.area-price-card header > span {
  font-size: 11px;
  color: #96a3b3;
}
.area-price-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 16px 18px;
}
.area-price-row + .area-price-row {
  border-top: 1px solid #f1f3f7;
}
.area-price-row > div:first-child {
  flex: 1;
  min-width: 0;
  font-size: 13px;
  color: #5c7088;
}
.area-price-row small {
  display: block;
  font-size: 11px;
  color: #bc8a49;
  margin-top: 5px;
}
.price-unit {
  font-size: 12px;
  color: #92a0b2;
}
.inventory-heading {
  padding-top: 22px;
  border-top: 1px solid #edf1f5;
}
.area-price-card header {
  padding: 16px 18px;
  background: #f8fafc;
  border-bottom: 1px solid #edf1f5;
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.area-price-card header strong {
  font-size: 15px;
  color: #36516d;
}
.area-price-card header span {
  font-size: 11px;
  color: #95a3b4;
}
.area-price-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 18px;
}
.area-price-row + .area-price-row {
  border-top: 1px solid #f1f3f6;
}
.area-price-row > div:first-child {
  flex: 1;
  min-width: 0;
}
.default-area-options {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  flex-basis: 100%;
  padding: 10px 12px;
  background: #f8fafc;
  border: 1px dashed #e2e9f2;
  border-radius: 8px;
}
.default-area-options > span {
  font-size: 12px;
  color: #96a1b0;
  margin-right: 4px;
}
.default-area-options .el-button {
  margin: 0;
}
.default-area-options .el-button.is-disabled {
  opacity: 0.55;
}
/* Compact working layout for creating and editing tickets. */
.editor-section {
  display: contents;
}
.editor-progress {
  color: #71847b;
  font-size: 12px;
  white-space: nowrap;
}
.simple-editor {
  min-height: 0;
  box-shadow: none;
}
.simple-editor .editor-heading {
  padding: 14px 18px;
}
.simple-editor .editor-heading h2 {
  font-size: 19px;
}
.simple-editor .editor-body {
  display: grid;
  grid-template-columns: minmax(340px, 0.9fr) minmax(420px, 1.1fr);
  gap: 14px;
  width: 100%;
  max-width: none;
  margin: 0;
  padding: 14px 18px;
  box-sizing: border-box;
  min-height: 0;
  align-items: start;
  background: #f7faf8;
}
.simple-editor .editor-section {
  display: block;
  min-width: 0;
  padding: 14px;
  border: 1px solid #e1eae5;
  border-radius: 8px;
  background: white;
}
.simple-editor .pricing-section,
.simple-editor .editor-error {
  grid-column: 1 / -1;
}
.inline-session-section {
  grid-column: 1 / -1;
}
.simple-editor .editor-error {
  margin: 0;
}
.simple-editor .simple-section-title {
  gap: 8px;
  margin: 0 0 12px;
}
.simple-editor .simple-section-title h3 {
  font-size: 14px;
  color: #284b3c;
}
.simple-editor .simple-section-title .el-button {
  padding: 0;
  height: auto;
}
.simple-editor .product-form-layout {
  grid-template-columns: 104px minmax(0, 1fr);
  gap: 12px;
  margin: 0;
  padding: 0;
  max-width: none;
  border: 0;
  border-radius: 0;
}
.simple-editor .product-fields :deep(.el-form-item) {
  margin-bottom: 10px;
}
.simple-editor .product-fields :deep(.el-form-item:last-child) {
  margin-bottom: 0;
}
.simple-editor .product-fields :deep(.el-form-item__label) {
  width: 76px !important;
  font-size: 12px;
  color: #52665a;
}
.simple-editor .product-fields :deep(.el-textarea__inner) {
  line-height: 1.6;
}
.simple-editor .simple-dates {
  padding: 0;
  border: 0;
  margin: 0 0 10px;
  gap: 8px;
  border-radius: 0;
}
.simple-editor .simple-dates > label {
  min-width: 58px;
  font-size: 12px;
}
.simple-editor .simple-dates :deep(.el-date-editor) {
  flex: 1;
  min-width: 220px;
}
.simple-editor .simple-dates :deep(.el-switch) {
  margin-left: auto;
}
.simple-editor .overwrite-note {
  padding: 8px 10px;
  margin: 0 0 10px;
  gap: 6px;
  flex-wrap: wrap;
}
.simple-editor .dimensions-table {
  border-radius: 6px;
  border-color: #e7eee9;
}
.simple-editor .dimension-row {
  min-height: 0;
  padding: 8px 10px;
  gap: 8px;
}
.simple-editor .dimension-label {
  width: 58px;
  min-width: 58px;
  padding-top: 5px;
  background: none;
}
.simple-editor .dimension-label strong {
  font-size: 12px;
}
.simple-editor .value-chips {
  gap: 6px;
}
.simple-editor .value-chips :deep(.el-tag) {
  height: 28px;
  font-size: 12px;
  padding: 0 8px;
}
.simple-editor .default-area-options {
  padding: 6px 8px;
  gap: 5px;
}
.simple-editor .simple-ticket-entry {
  padding: 0 0 10px;
  border: 0;
  gap: 8px;
}
.simple-editor .date-toolbar {
  margin: 0 0 10px;
  padding: 10px;
}
.simple-editor .price-tabs {
  margin: 0;
}
.single-price-tab :deep(.el-tabs__header) {
  display: none;
}
.pricing-workspace {
  display: grid;
  grid-template-columns: minmax(320px, 0.8fr) minmax(480px, 1.2fr);
  gap: 16px;
  align-items: start;
}
.price-panel,
.stock-panel {
  min-width: 0;
}
.area-pricing-heading,
.inventory-heading {
  display: flex;
  align-items: baseline;
  gap: 8px;
  margin: 0 0 8px;
  padding: 0;
  border: 0;
}
.area-pricing-heading h4,
.inventory-heading h4 {
  margin: 0;
  font-size: 13px;
  color: #345442;
}
.area-pricing-heading p,
.inventory-heading p {
  margin: 0;
  font-size: 11px;
  color: #8a988f;
}
.price-matrix {
  border: 1px solid #e2ebe5;
  border-radius: 6px;
  overflow: hidden;
  --el-table-header-bg-color: #f5f8f6;
  --el-table-border-color: #eaf0ec;
}
.mixed-price-note {
  display: block;
  color: #a67b46;
  line-height: 1.5;
  font-size: 11px;
}
.simple-editor .sku-table :deep(th.el-table__cell),
.price-matrix :deep(th.el-table__cell) {
  height: 36px;
  padding: 5px 0;
  font-size: 12px;
}
.simple-editor .sku-table :deep(td.el-table__cell),
.price-matrix :deep(td.el-table__cell) {
  height: 40px;
  padding: 4px 0;
  font-size: 12px;
}
.simple-editor .table-note {
  margin: 8px 0 0;
  font-size: 11px;
}
.simple-editor .editor-footer {
  position: sticky;
  bottom: 0;
  z-index: 5;
  padding: 10px 18px;
  margin: 0;
  box-shadow: 0 -3px 12px #29473606;
}
.simple-editor .footer-actions .el-button {
  min-width: 96px;
  border-radius: 6px;
}
.simple-editor .footer-hint {
  font-size: 12px;
}
@media (max-width: 1100px) {
  .simple-editor .editor-body {
    grid-template-columns: 1fr;
  }
  .pricing-workspace {
    grid-template-columns: 1fr;
    gap: 16px;
  }
}
@media (max-width: 600px) {
  .simple-editor .editor-body {
    padding: 10px;
    gap: 10px;
  }
  .simple-editor .editor-section {
    padding: 10px;
  }
  .simple-editor .editor-heading {
    padding: 12px;
    flex-wrap: wrap;
    gap: 8px;
  }
  .simple-editor .product-form-layout {
    grid-template-columns: 80px minmax(0, 1fr);
  }
  .simple-editor .product-fields :deep(.el-form-item) {
    display: block;
  }
  .simple-editor .product-fields :deep(.el-form-item__label) {
    height: 24px;
    line-height: 24px;
  }
  .simple-editor .editor-footer {
    position: static;
    padding: 10px;
  }
  .simple-editor .footer-hint {
    display: none;
  }
  .simple-editor .footer-actions {
    margin-left: auto;
  }
  .editor-progress {
    display: none;
  }
}
.inventory-batch {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  padding: 10px 0;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.inventory-batch :deep(.el-input-number) {
  width: 140px;
}
</style>
