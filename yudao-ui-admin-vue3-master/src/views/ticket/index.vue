<template>
  <div
    class="ticket-workbench"
    :class="{
      'editor-active': goodsEditing && tab === 'products',
      'compact-overview': isOverview,
      'business-compact': !isOverview && !(goodsEditing && tab === 'products'),
      'orders-active': tab === 'orders' && !isOverview
    }"
  >
    <el-alert
      v-if="paymentModeLoaded && simulatedPayment && tab !== 'payments'"
      title="测试环境 · 模拟支付，不会真实扣款"
      type="warning"
      :closable="false"
      show-icon
      class="payment-mode-note"
    />
    <el-alert v-if="paymentModeError" :title="paymentModeError" type="info" :closable="false"
      ><el-button link @click="loadPaymentMode">重新读取支付模式</el-button></el-alert
    >
    <div v-if="canConfigure && !isOverview" class="workspace-breadcrumb">
      <el-button :icon="ArrowLeft" :disabled="saving" @click="navigateMenu('channels')"
        >返回小程序</el-button
      >
    </div>
    <div v-if="isOverview" class="ticket-header compact-app-header">
      <div class="app-title-line"
        ><h1>我的小程序</h1><span>共 {{ channels.length }} 个</span
        ><span class="enabled-count">已启用 {{ channels.filter((c) => c.enabled).length }}</span
        ><span>待启用 {{ channels.filter((c) => !c.enabled).length }}</span></div
      >
      <div class="header-actions"
        ><el-button v-hasPermi="['ticket:order:query']" @click="showAllUsers">用户管理</el-button
        ><el-button @click="showAllOrders">全部订单</el-button
        ><el-button
          v-hasPermi="['ticket:config:update']"
          type="primary"
          :icon="Plus"
          @click="editChannel()"
          >添加小程序</el-button
        ></div
      >
    </div>
    <div class="workspace" :class="{ 'app-overview': isOverview }">
      <el-alert v-if="channelsError" :title="channelsError" type="error" :closable="false" show-icon
        ><el-button link type="primary" @click="loadChannels">重新加载小程序</el-button></el-alert
      >
      <div v-if="canConfigure && !isOverview && tab !== 'payments'" class="channel-selector">
        <span>{{
          ['orders', 'reports', 'refunds'].includes(tab) ? '来源小程序' : '当前小程序'
        }}</span>
        <el-select
          :model-value="channelId"
          :clearable="['orders', 'reports', 'refunds', 'users'].includes(tab)"
          :placeholder="
            ['orders', 'reports', 'refunds', 'users'].includes(tab)
              ? '全部小程序'
              : '选择要管理的小程序'
          "
          filterable
          :loading="channelsLoading"
          :disabled="saving"
          style="width: 260px"
          @change="
            (id) =>
              id
                ? manageChannel(id, tab)
                : tab === 'refunds'
                  ? showAllRefunds()
                  : tab === 'reports'
                    ? showAllReports()
                    : tab === 'users'
                      ? showAllUsers()
                      : showAllOrders()
          "
        >
          <el-option v-for="c in channels" :key="c.id" :label="c.name" :value="c.id!" />
        </el-select>
        <el-tag
          v-if="selectedChannel"
          :type="selectedChannel.enabled ? 'success' : 'info'"
          effect="light"
          >{{ selectedChannel.enabled ? '已启用' : '待启用' }}</el-tag
        >
        <span v-else-if="['orders', 'reports', 'refunds', 'users'].includes(tab)">全部小程序</span
        ><el-button
          v-if="selectedChannel"
          v-hasPermi="['ticket:config:update']"
          class="channel-settings-button"
          link
          type="primary"
          @click="editChannel(selectedChannel)"
          >小程序设置</el-button
        >
      </div>
      <el-tabs v-model="tab">
        <el-tab-pane v-if="canPaymentConfigure" label="微信支付" name="payments"
          ><TicketPaymentSettings
            v-if="tab === 'payments'"
            ref="paymentSettingsRef"
            @mode-change="onPaymentModeChange"
        /></el-tab-pane>
        <el-tab-pane v-if="isOverview" label="我的小程序" name="channels">
          <div class="apps-toolbar"
            ><el-input
              v-model="appQuery"
              clearable
              placeholder="搜索小程序名称 / AppID"
              aria-label="搜索小程序名称或AppID"
              class="apps-search"
            /><el-select v-model="appStatus" aria-label="筛选小程序状态" class="apps-status"
              ><el-option label="全部状态" value="all" /><el-option
                label="已启用"
                value="enabled" /><el-option label="待启用" value="disabled" /></el-select
            ><span class="apps-result-count">{{ filteredApps.length }} 个小程序</span
            ><el-button :loading="channelsLoading" @click="loadChannels">刷新</el-button></div
          >
          <el-skeleton v-if="channelsLoading" :rows="4" animated />
          <div v-else-if="channelsError" class="empty-panel"
            ><h3>小程序列表暂时没有加载成功</h3
            ><p>请检查网络后重试，已有配置不会因加载失败而丢失。</p
            ><el-button @click="loadChannels">重新加载</el-button></div
          >
          <div v-else-if="!channels.length" class="empty-panel"
            ><div class="empty-icon"><Shop /></div><h3>先添加你的第一个小程序</h3
            ><p>添加后，就能给它设置门票、图片和客服，查看它的订单。</p
            ><el-button
              v-hasPermi="['ticket:config:update']"
              type="primary"
              size="large"
              :icon="Plus"
              @click="editChannel()"
              >添加第一个小程序</el-button
            ><small>已有多个小程序？依次添加即可，无需再开一个后台。</small></div
          >
          <template v-else>
            <el-table
              :data="pagedApps"
              row-key="id"
              class="apps-table"
              :max-height="'calc(100vh - 330px)'"
              empty-text="没有符合条件的小程序"
              stripe
            >
              <el-table-column label="小程序名称" min-width="170"
                ><template #default="{ row }"
                  ><el-button
                    class="app-name-link"
                    link
                    type="primary"
                    :disabled="saving"
                    @click="manageChannel(row.id, 'products')"
                    >{{ row.name }}</el-button
                  ></template
                ></el-table-column
              >
              <el-table-column prop="appid" label="AppID" width="200" show-overflow-tooltip />
              <el-table-column label="状态" width="92"
                ><template #default="{ row }"
                  ><el-tag size="small" :type="row.enabled ? 'success' : 'info'">{{
                    row.enabled ? '已启用' : '待启用'
                  }}</el-tag></template
                ></el-table-column
              >
              <el-table-column label="业务管理" min-width="326"
                ><template #default="{ row }"
                  ><div class="app-row-actions"
                    ><el-button link type="primary" @click="manageChannel(row.id, 'home')"
                      >首页</el-button
                    ><el-button link type="primary" @click="manageChannel(row.id, 'agreements')"
                      >协议</el-button
                    ><el-button link type="primary" @click="manageChannel(row.id, 'products')"
                      >门票</el-button
                    ><el-button
                      v-hasPermi="['ticket:order:query']"
                      link
                      type="primary"
                      @click="manageChannel(row.id, 'orders')"
                      >订单</el-button
                    ><el-button
                      v-hasPermi="['ticket:refund:query']"
                      link
                      type="primary"
                      @click="manageChannel(row.id, 'refunds')"
                      >退款</el-button
                    ><el-button link type="primary" @click="manageChannel(row.id, 'supports')"
                      >客服</el-button
                    ></div
                  ></template
                ></el-table-column
              >
              <el-table-column label="接入配置" width="150" fixed="right"
                ><template #default="{ row }"
                  ><div class="app-row-actions"
                    ><el-button v-hasPermi="['ticket:config:update']" link @click="openWechat(row)"
                      >微信接入</el-button
                    ><el-button v-hasPermi="['ticket:config:update']" link @click="editChannel(row)"
                      >设置</el-button
                    ></div
                  ></template
                ></el-table-column
              >
            </el-table>
            <div class="apps-pagination"
              ><el-pagination
                v-model:current-page="appPage"
                v-model:page-size="appPageSize"
                :page-sizes="[10, 20, 50]"
                :total="filteredApps.length"
                layout="total, sizes, prev, pager, next"
            /></div>
          </template>
        </el-tab-pane>
        <el-tab-pane v-if="canConfigure" label="首页设置" name="home"
          ><TicketHomeSettings
            v-if="channelId && tab === 'home'"
            :key="channelId"
            :channel-id="channelId" /><el-empty v-else-if="!channelId" description="请先选择小程序"
        /></el-tab-pane>
        <el-tab-pane v-if="canConfigure" label="协议管理" name="agreements">
          <TicketAgreements
            v-if="channelId && tab === 'agreements'"
            :key="channelId"
            ref="agreementsRef"
            :channel-id="channelId"
            :channels="channels"
          />
          <el-empty v-else-if="!channelId" description="请先选择要管理协议的小程序" />
        </el-tab-pane>
        <el-tab-pane v-if="canConfigure" label="门票管理" name="products">
          <el-empty v-if="!channelId" description="请先在上方选择小程序" />
          <template v-else>
            <el-alert v-if="productError" :title="productError" type="error" :closable="false"
              ><el-button link @click="loadChannelData">重新加载</el-button></el-alert
            >
            <TicketGoodsManager
              ref="goodsManagerRef"
              :key="channelId"
              :channel-id="channelId"
              :legacy-products="products"
              @edit-legacy="editProduct"
              @schedule-legacy="scheduleProduct = $event"
              @updated="loadChannelData"
              @editing-change="goodsEditing = $event"
            />
          </template>
        </el-tab-pane>
        <el-tab-pane v-if="canConfigure" label="价格日历" name="calendar"
          ><el-empty v-if="!channelId" description="请先在上方选择小程序" /><TicketCalendarOverview
            v-else
            :key="channelId"
            :channel-id="channelId"
            :legacy-products="products"
        /></el-tab-pane>
        <el-tab-pane v-if="canConfigure" label="客服设置" name="supports">
          <div class="section-heading"
            ><div
              ><h2>{{ selectedChannel ? selectedChannel.name + '的客服' : '客服管理' }}</h2
              ><p>配置客服电话或微信在线客服。</p></div
            ></div
          >
          <el-empty v-if="!channelId" description="先返回小程序列表，点击要管理的小程序"
            ><el-button type="primary" plain @click="showApps">去选择小程序</el-button></el-empty
          >
          <template v-else
            ><el-alert v-if="supportError" :title="supportError" type="error" :closable="false"
              ><el-button link @click="loadChannelData">重新加载</el-button></el-alert
            ><el-button
              v-hasPermi="['ticket:config:update']"
              type="primary"
              :disabled="supportLoading || !!supportError"
              @click="editSupport()"
              >添加联系方式</el-button
            >
            <el-table v-if="!supportError" v-loading="supportLoading" :data="supports"
              ><template #empty
                ><div class="table-empty"
                  ><strong>给游客留一个联系方式</strong
                  ><p>推荐先添加客服电话，游客遇到问题时可以直接拨打。</p></div
                ></template
              ><el-table-column label="名称" prop="name" /><el-table-column label="方式"
                ><template #default="{ row }">{{
                  supportKinds[row.kind]
                }}</template></el-table-column
              >
              <el-table-column label="游客看到的联系方式" min-width="220"
                ><template #default="{ row }"
                  ><span>{{
                    row.kind === 'NATIVE' ? '点击按钮进入微信在线客服' : row.value
                  }}</span></template
                ></el-table-column
              ><el-table-column label="显示顺序" prop="sortOrder" /><el-table-column label="状态"
                ><template #default="{ row }">{{
                  row.enabled ? '启用' : '停用'
                }}</template></el-table-column
              >
              <el-table-column label="操作"
                ><template #default="{ row }"
                  ><el-button
                    v-hasPermi="['ticket:config:update']"
                    type="primary"
                    link
                    @click="editSupport(row)"
                    >修改客服</el-button
                  ></template
                ></el-table-column
              >
            </el-table></template
          >
        </el-tab-pane>
        <el-tab-pane
          v-if="!isOverview && checkPermi(['ticket:order:query'])"
          label="用户管理"
          name="users"
          ><TicketUserPanel v-if="tab === 'users'" :channel-id="channelId"
        /></el-tab-pane>
        <el-tab-pane
          v-if="!isOverview && checkPermi(['ticket:order:query'])"
          label="订单查看"
          name="reports"
          ><TicketOrderReport v-if="tab === 'reports'" :channel-id="channelId" :channels="channels"
        /></el-tab-pane>
        <el-tab-pane v-if="!isOverview" label="订单与取票" name="orders">
          <div class="section-heading"
            ><div
              ><h2>{{ selectedChannel ? selectedChannel.name + '的订单' : '全部小程序的订单' }}</h2
              ><p>核对订单信息，直接在订单后办理退款。</p></div
            ></div
          >
          <el-form class="order-filters" inline @submit.prevent="searchOrders">
            <el-form-item>
              <el-input v-model="orderNo" clearable maxlength="80" aria-label="搜索订单号"
                placeholder="订单号（支持部分匹配）" @keyup.enter="searchOrders" />
            </el-form-item>
            <el-form-item>
              <el-input v-model="productName" clearable maxlength="80" aria-label="搜索门票名称"
                placeholder="门票名称（支持关键词）" @keyup.enter="searchOrders" />
            </el-form-item>
            <el-form-item label="取票查询">
              <el-select
                v-model="pickupType"
                clearable
                placeholder="两种信息都查"
                style="width: 180px"
              >
                <el-option label="手机号后六位" value="PHONE" /><el-option
                  label="身份证后六位"
                  value="ID"
                />
              </el-select>
            </el-form-item>
            <el-form-item
              ><el-input
                v-model="suffix"
                maxlength="6"
                placeholder="输入取票信息后六位"
                clearable
                @keyup.enter="searchOrders"
            /></el-form-item>
            <el-form-item
              ><el-button type="primary" :loading="loading" @click="searchOrders"
                >查找订单</el-button
              ><el-button @click="resetSearch">重置</el-button></el-form-item
            >
          </el-form>
          <el-alert
            v-if="suffix && orders.length > 1"
            title="后六位对应多笔订单，请再核对场次、票数或完整订单号后交票。"
            type="warning"
            :closable="false"
            show-icon
          />
          <el-alert v-if="ordersError" :title="ordersError" type="error" :closable="false"
            ><el-button link @click="loadOrders">重新加载订单</el-button></el-alert
          >
          <el-table v-if="!ordersError" v-loading="loading" :data="orders" row-key="id">
            <template #empty
              ><div class="table-empty"
                ><strong>{{ suffix ? '没有找到符合条件的订单' : '当前还没有订单' }}</strong
                ><p>{{
                  suffix
                    ? '请核对后六位和信息类型，或清空条件查看。'
                    : '游客购买后，订单会显示在这里。'
                }}</p></div
              ></template
            >
            <el-table-column v-if="canConfigure && !selectedChannel" label="来源" width="115"
              ><template #default="{ row }"
                ><el-tag effect="plain">{{ channelName(row.channelId) }}</el-tag></template
              ></el-table-column
            >
            <el-table-column
              label="订单号"
              prop="id"
              width="170"
              class-name="order-id-cell"
            />
            <el-table-column label="门票 / 场次" min-width="220" class-name="order-product-cell"
              ><template #default="{ row }"
                >{{ row.productName }}<br /><small>{{ performanceText(row) }}</small></template
              ></el-table-column
            >
            <el-table-column label="金额 / 数量" width="125"
              ><template #default="{ row }"
                ><strong class="order-amount">¥{{ money(row.amount) }}</strong
                ><span class="order-quantity" :class="{ 'multiple-tickets': row.quantity > 1 }"
                  >{{ row.quantity }}张</span
                ><small class="order-meta">{{
                  row.simulatedPayment ? '模拟支付' : '微信支付'
                }}</small></template
              ></el-table-column
            >
            <el-table-column label="取票人" width="185"
              ><template #default="{ row }"
                ><TicketVisitorInfo
                  :order-id="row.id"
                  :name="row.guestNameMasked"
                  :mobile="row.guestMobileMasked"
                  :id-card="row.guestIdMasked"
                  hide-mobile
                  @loaded="row.guestMobileFull = $event.mobile" /></template
            ></el-table-column>
            <el-table-column label="手机号" width="140"
              ><template #default="{ row }"
                ><span class="order-mobile">{{
                  row.guestMobileFull || row.guestMobileMasked || '未登记'
                }}</span></template
              ></el-table-column
            >
            <el-table-column label="订单状态" width="110"
              ><template #default="{ row }"
                ><el-tag :type="row.status === 'PAID' ? 'success' : 'info'">{{
                  statusText(row)
                }}</el-tag
                ><small
                  v-if="
                    row.refundStatus &&
                    row.refundStatus !== 'NONE' &&
                    refundStatusLabels[row.refundStatus] !== statusText(row)
                  "
                  class="order-meta"
                  >{{ refundStatusLabels[row.refundStatus] }}</small
                ></template
              ></el-table-column
            >
            <el-table-column label="操作" width="125" fixed="right"
              ><template #default="{ row }">
                <el-button type="primary" link @click="openOrder(row)">详情</el-button>
                <el-button
                  v-if="canStartRefund(row) && canRefundOrder"
                  type="primary"
                  link
                  @click="openOrder(row, true)"
                  >退款</el-button
                >
              </template></el-table-column
            >
          </el-table>
          <div class="pager"
            ><el-button :disabled="page === 1" @click="turnPage(-1)">上一页</el-button
            ><span>第 {{ page }} 页</span
            ><el-button
              :disabled="orders.length < 20 || loading || !!ordersError"
              @click="turnPage(1)"
              >下一页</el-button
            ></div
          >
        </el-tab-pane>
        <el-tab-pane v-if="checkPermi(['ticket:refund:query'])" label="退款记录" name="refunds"
          ><TicketRefundPanel
            v-if="tab === 'refunds'"
            :channel-id="channelId"
            :channel-name="selectedChannel?.name"
        /></el-tab-pane>
      </el-tabs>
    </div>
  </div>
  <TicketOrderDialog :key="channelId || 'all'" ref="orderDialogRef" @updated="loadOrders" />
  <el-dialog
    class="friendly-dialog"
    v-model="dialogOpen"
    :title="dialogTitle"
    width="min(680px, 94vw)"
    destroy-on-close
    :close-on-click-modal="false"
    :before-close="closeDialog"
  >
    <el-alert
      v-if="saveError"
      :title="saveError"
      description="填写内容已保留，请按提示处理后重试。"
      type="error"
      :closable="false"
      show-icon
      class="save-error"
    />
    <div class="dialog-context">{{
      editing === 'channel'
        ? '同一个后台可以添加多个小程序，资料后续可以修改。'
        : '本次设置仅用于：' + (channels.find((c) => c.id === form.channelId)?.name || '当前小程序')
    }}</div>
    <el-form
      ref="formRef"
      :model="form"
      label-position="top"
      :disabled="saving"
      class="friendly-form"
    >
      <template v-if="editing === 'channel'">
        <el-form-item label="小程序名称" prop="name" :rules="nameRules"
          ><el-input
            v-model="form.name"
            maxlength="60"
            show-word-limit
            placeholder="例如：西安千古情官方购票"
          /><div class="field-help"
            >用你容易区分的名称，管理多个小程序时不会弄混。</div
          ></el-form-item
        >
        <el-form-item label="小程序 AppID" prop="appid" :rules="appidRules"
          ><el-input
            v-model="form.appid"
            :disabled="!!form.id"
            placeholder="粘贴 wx 开头的编号"
            maxlength="18"
            @blur="normalizeChannelAppid"
          /><div class="field-help"
            >在哪里找：微信公众平台 → 设置 → 基本设置 → 账号信息。{{
              form.id
                ? '添加后不能更换编号，另一个小程序请单独添加。'
                : '请复制 wx 开头的完整编号，不是小程序名称。'
            }}</div
          ></el-form-item
        >
        <p class="field-help">首页图片、文字和动效请进入该小程序的“首页设置”，保存草稿后发布。</p>
        <p class="field-help">微信登录和收款在接入设置中管理。</p>
      </template>
      <template v-if="editing === 'product'">
        <div class="dialog-context">① 填票档资料 → ② 设置价格日历 → ③ 预览上架</div>
        <el-form-item label="票档名称" prop="name" :rules="nameRules"
          ><el-input
            v-model="form.name"
            maxlength="80"
            placeholder="例如：贵宾区成人票、一大一优待套餐"
        /></el-form-item>
        <el-form-item label="怎么售卖？">
          <el-radio-group v-model="form.scheduled"
            ><el-radio-button :value="true">按日期和场次售卖</el-radio-button
            ><el-radio-button :value="false">固定价格门票</el-radio-button></el-radio-group
          >
          <div class="field-help">{{
            form.scheduled
              ? '保存后，在价格日历中自由添加日期、场次和价格。'
              : '使用固定价格和总库存，不需要选择演出排期。'
          }}</div>
        </el-form-item>
        <el-form-item
          v-if="!form.scheduled"
          label="使用时间说明"
          prop="sessionLabel"
          :rules="required"
          ><el-input
            v-model="form.sessionLabel"
            placeholder="填写实际适用时间或有效期"
            maxlength="80"
        /></el-form-item>
        <el-form-item label="门票封面（选填）" prop="coverUrl" :rules="imageRules"
          ><UploadImg
            v-model="form.coverUrl"
            width="260px"
            height="130px"
            optimize-image
            :image-max-edge="1200"
            ><template #empty><Picture /><span>点击上传门票图片</span></template
            ><template #tip>支持 JPG、PNG，5MB 以内。</template></UploadImg
          ><el-input
            v-model="form.coverUrl"
            class="image-url"
            placeholder="或粘贴已有的 HTTPS 图片链接"
        /></el-form-item>
        <TicketMapFields
          class="legacy-map-fields"
          v-model:map-url="form.mapUrl"
          v-model:seat-map-url="form.seatMapUrl"
        />
        <el-form-item label="购票说明" prop="description" :rules="required"
          ><el-input
            v-model="form.description"
            type="textarea"
            :rows="4"
            maxlength="2000"
            show-word-limit
            placeholder="请写明包含什么、在哪里取票、入场要求和注意事项。"
        /></el-form-item>
        <el-form-item v-if="!form.scheduled" label="每张 / 每套售价（元）"
          ><el-input-number v-model="priceYuan" :precision="2" :min="0.01" :max="1000000"
        /></el-form-item>
        <el-form-item v-if="!form.scheduled" label="总共可售数量"
          ><el-input-number
            v-model="form.stock"
            :min="(form.held || 0) + (form.sold || 0)"
            :max="10000000"
            :precision="0"
          /><div class="field-help">{{
            form.scheduled
              ? '实际可售数量按场次计算。'
              : `其中已售出 ${form.sold || 0}，付款中暂占 ${form.held || 0}，总量不能低于两者之和。`
          }}</div></el-form-item
        >
        <el-collapse
          ><el-collapse-item title="套餐、优待条件和附加体验（有需要再填）" name="package">
            <el-form-item label="座席区域（选填）"
              ><el-input v-model="form.areaName" maxlength="40" placeholder="例如：贵宾区"
            /></el-form-item>
            <el-form-item label="销售单位"
              ><el-radio-group v-model="form.unit"
                ><el-radio value="张">张</el-radio
                ><el-radio value="套">套</el-radio></el-radio-group
              ></el-form-item
            >
            <el-form-item label="每张 / 每套包含人数"
              ><span>成人</span
              ><el-input-number v-model="form.adultCount" :min="0" :max="20" :precision="0" /><span
                >优待游客</span
              ><el-input-number v-model="form.discountCount" :min="0" :max="20" :precision="0"
            /></el-form-item>
            <el-form-item :label="form.discountCount ? '优待适用条件（必填）' : '适用条件（选填）'"
              ><el-input
                v-model="form.eligibility"
                type="textarea"
                maxlength="2000"
                placeholder="按实际政策填写适用人群、年龄或身高要求，以及需出示的凭证。"
            /></el-form-item>
            <el-form-item label="包含体验（选填）"
              ><el-input
                v-model="form.experience"
                maxlength="500"
                placeholder="例如：包含一次手工体验，请写清使用方式。"
            /></el-form-item>
            <div class="field-help"
              >套餐库存按“套”计算。请按各票档独立分配可售库存，避免不同套餐重复占用同一批座位。</div
            >
          </el-collapse-item></el-collapse
        >
      </template>
      <template v-if="editing === 'support'">
        <el-form-item label="客服名称" prop="name" :rules="nameRules"
          ><el-input v-model="form.name" maxlength="40" placeholder="例如：购票客服、现场取票咨询"
        /></el-form-item>
        <el-form-item label="游客怎么联系客服"
          ><el-select v-model="form.kind" @change="changeSupportKind"
            ><el-option
              v-for="(label, value) in supportKinds"
              :key="value"
              :label="label"
              :value="value" /></el-select
        ></el-form-item>
        <el-form-item
          v-if="form.kind === 'PHONE'"
          label="电话号码"
          prop="value"
          :rules="phoneRules"
        >
          <el-input
            v-model="form.value"
            maxlength="30"
            placeholder="输入能够接通的手机号或座机号"
          />
        </el-form-item>
        <el-alert
          v-if="form.kind === 'NATIVE'"
          title="游客会进入当前小程序的微信客服会话。"
          description="还需要在微信公众平台为这个小程序添加客服人员，否则可能无人接待。"
          type="info"
          :closable="false"
          show-icon
        />
        <el-form-item label="显示顺序"
          ><el-input-number v-model="form.sortOrder" :min="0" :precision="0" /><div
            class="field-help"
            >数字越小越靠前。不确定时保留 0 即可。</div
          ></el-form-item
        >
      </template>
      <el-form-item
        v-if="editing !== 'product' || !form.scheduled || form.id"
        :label="
          editing === 'channel'
            ? '是否启用这个小程序'
            : editing === 'product'
              ? '是否让游客看到这张门票'
              : '是否在小程序显示'
        "
        ><el-switch
          v-model="form.enabled"
          :active-text="editing === 'product' ? '上架' : '启用'"
          :inactive-text="editing === 'product' ? '先保存，不上架' : '暂不启用'"
        /><div v-if="editing === 'channel'" class="field-help"
          >新添加时建议先准备资料，确认微信登录、收款接入和门票配置后，再启用。</div
        ></el-form-item
      >
    </el-form>
    <template #footer
      ><el-button :disabled="saving" @click="dialogOpen = false">暂不修改</el-button
      ><el-button type="primary" :loading="saving" @click="save">{{
        editing === 'channel' && !form.id
          ? '保存，去添加门票'
          : editing === 'product'
            ? form.scheduled && !form.id
              ? '保存，去设置价格日历'
              : form.enabled
                ? '保存并上架'
                : '保存，暂不上架'
            : '保存设置'
      }}</el-button></template
    >
  </el-dialog>
  <el-dialog
    v-model="wechatOpen"
    title="微信接入"
    width="min(520px, 94vw)"
    :close-on-click-modal="false"
    :show-close="!wechatSaving"
    :close-on-press-escape="!wechatSaving"
    @closed="clearWechatSecret"
  >
    <p
      ><strong>{{ wechatChannel?.name }}</strong> · {{ wechatChannel?.appid }}</p
    >
    <el-skeleton v-if="wechatLoading" :rows="2" animated />
    <template v-else>
      <el-tag :type="wechatConfigured ? 'success' : 'info'">{{
        wechatConfigured ? '已配置（未验证微信接口）' : '尚未配置'
      }}</el-tag>
      <p class="field-help"
        >填写此小程序的
        AppSecret，用于微信登录及手机号授权。保存后即时生效；已有密钥不会回显，不填写则保留原配置。</p
      >
      <el-form label-position="top" @submit.prevent="saveWechat">
        <el-form-item label="AppSecret"
          ><el-input
            v-model="wechatSecret"
            type="password"
            autocomplete="new-password"
            placeholder="从微信公众平台复制32位 AppSecret"
            :maxlength="32"
            :disabled="wechatSaving"
        /></el-form-item>
      </el-form>
      <p class="field-help"
        >在微信公众平台 → 开发管理 →
        开发设置查看。此处配置的是登录密钥，不是支付商户密钥。手机号接口仍需小程序具备相应权限。</p
      >
    </template>
    <el-alert v-if="wechatError" :title="wechatError" type="error" :closable="false" />
    <template #footer
      ><el-button :disabled="wechatSaving" @click="wechatOpen = false">关闭</el-button
      ><el-button v-if="wechatError && !wechatChannel" @click="wechatOpen = false">返回</el-button
      ><el-button
        type="primary"
        :loading="wechatSaving"
        :disabled="wechatLoading || !wechatChannel || !wechatSecret"
        @click="saveWechat"
        >保存密钥</el-button
      ></template
    >
  </el-dialog>
  <TicketSchedulePanel
    v-if="scheduleProduct"
    :key="scheduleProduct.id"
    :product="products.find((p) => p.id === scheduleProduct?.id) || scheduleProduct"
    @close="scheduleProduct = undefined"
    @updated="loadChannelData"
  />
</template>

<script setup lang="ts">
import TicketUserPanel from './TicketUserPanel.vue'
import TicketOrderReport from './TicketOrderReport.vue'
import TicketMapFields from './TicketMapFields.vue'
import TicketOrderDialog from './TicketOrderDialog.vue'
import { canStartRefund, orderStatus, performanceText } from './order-display'
import TicketVisitorInfo from './TicketVisitorInfo.vue'
import { computed, onMounted, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { useRoute, onBeforeRouteLeave } from 'vue-router'
import {
  ticketSection,
  ticketSections,
  registerTicketNavigation,
  type TicketSection
} from '@/config/ticketNavigation'
import { ElMessage } from 'element-plus'
import type { FormInstance, FormItemRule } from 'element-plus'
import { Plus, ArrowLeft, Shop, Picture } from '@element-plus/icons-vue'
import { UploadImg } from '@/components/UploadFile'
import { checkPermi } from '@/utils/permission'
import * as api from '@/api/ticket'
import TicketSchedulePanel from './TicketSchedulePanel.vue'
import TicketGoodsManager from './TicketGoodsManager.vue'
import TicketCalendarOverview from './TicketCalendarOverview.vue'
import TicketRefundPanel from './TicketRefundPanel.vue'
import TicketAgreements from './TicketAgreements.vue'
import TicketHomeSettings from './TicketHomeSettings.vue'
import TicketPaymentSettings from './TicketPaymentSettings.vue'
const refundStatusLabels: Record<string, string> = {
  NONE: '—',
  APPLIED: '待审核',
  PROCESSING: '退款处理中',
  SUCCESS: '已退款',
  REJECTED: '已拒绝',
  FAILED: '退款失败'
}
const route = useRoute()
const goodsEditing = ref(false)
const goodsManagerRef = ref<InstanceType<typeof TicketGoodsManager>>()
const agreementsRef = ref<InstanceType<typeof TicketAgreements>>()
const paymentSettingsRef = ref<InstanceType<typeof TicketPaymentSettings>>()
async function navigateMenu(target: string) {
  if (saving.value || target === tab.value) return
  if (tab.value === 'agreements' && agreementsRef.value && !(await agreementsRef.value.leave())) return
  if (goodsEditing.value && !(await goodsManagerRef.value?.leaveEditor())) return
  if (tab.value === 'payments' && !(await paymentSettingsRef.value?.leave())) return
  if (target === 'channels') showApps()
  else if (target === 'reports') {
    tab.value = 'reports'
  } else if (target === 'payments') {
    tab.value = 'payments'
  } else if (target === 'refunds') {
    tab.value = 'refunds'
  } else if (target === 'orders') {
    tab.value = 'orders'
    await loadOrders()
  } else if (!channelId.value && channels.value.length === 1 && channels.value[0].id) {
    await manageChannel(channels.value[0].id, target)
  } else tab.value = target
}

defineOptions({ name: 'TicketWorkbench' })
const canConfigure = computed(() => checkPermi(['ticket:config:query']))
const canPaymentConfigure = computed(() => checkPermi(['ticket:payment:query']))
const wechatOpen = ref(false)
const wechatChannel = ref<api.Channel>()
const wechatSecret = ref('')
const wechatConfigured = ref(false)
const wechatLoading = ref(false)
const wechatSaving = ref(false)
const wechatError = ref('')
let wechatRequest = 0
function clearWechatSecret() {
  wechatSecret.value = ''
  ++wechatRequest
}
async function openWechat(channel: api.Channel) {
  if (saving.value || wechatSaving.value) return
  wechatSecret.value = ''
  wechatError.value = ''
  wechatConfigured.value = false
  wechatChannel.value = channel
  wechatOpen.value = true
  wechatLoading.value = true
  const request = ++wechatRequest
  try {
    const state = await api.getWechatCredentialStatus(channel.id!)
    if (request === wechatRequest) wechatConfigured.value = state.configured
  } catch {
    if (request === wechatRequest) wechatError.value = '无法读取接入状态，请关闭后重试'
  } finally {
    if (request === wechatRequest) wechatLoading.value = false
  }
}
async function saveWechat() {
  if (wechatSaving.value || wechatLoading.value || !wechatChannel.value?.id) return
  if (!/^[0-9a-fA-F]{32}$/.test(wechatSecret.value)) {
    wechatError.value = '请完整填写32位 AppSecret'
    return
  }
  wechatSaving.value = true
  wechatError.value = ''
  try {
    await api.saveWechatCredential(wechatChannel.value.id, wechatSecret.value)
    wechatSecret.value = ''
    wechatConfigured.value = true
    ElMessage.success('密钥已加密保存，请在小程序重新尝试微信授权')
  } catch {
    wechatError.value = '保存失败，请检查权限与服务器密钥配置后重试'
  } finally {
    wechatSaving.value = false
  }
}
const simulatedPayment = ref(false)
const paymentModeLoaded = ref(false)
const paymentModeError = ref('')
function onPaymentModeChange(simulated: boolean) {
  simulatedPayment.value = simulated
  paymentModeLoaded.value = true
  paymentModeError.value = ''
}
async function loadPaymentMode() {
  paymentModeError.value = ''
  try {
    const mode = await api.getPaymentMode()
    simulatedPayment.value = mode.simulated
    paymentModeLoaded.value = true
  } catch {
    paymentModeError.value = '暂时无法读取支付模式，请重新读取后再测试付款。'
  }
}
const tab = ref('orders')
const channels = ref<api.Channel[]>([])
const appQuery = ref('')
const appStatus = ref('all')
const appPage = ref(1)
const appPageSize = ref(10)
const filteredApps = computed(() => {
  const query = appQuery.value.trim().toLowerCase()
  return channels.value.filter(
    (c) =>
      (appStatus.value === 'all' || (appStatus.value === 'enabled' ? c.enabled : !c.enabled)) &&
      (!query || c.name.toLowerCase().includes(query) || c.appid.toLowerCase().includes(query))
  )
})
const pagedApps = computed(() =>
  filteredApps.value.slice(
    (appPage.value - 1) * appPageSize.value,
    appPage.value * appPageSize.value
  )
)
watch([appQuery, appStatus, appPageSize], () => {
  appPage.value = 1
})
watch(
  () => filteredApps.value.length,
  (count) => {
    appPage.value = Math.min(appPage.value, Math.max(1, Math.ceil(count / appPageSize.value)))
  }
)

const channelId = ref<number>()
const selectedChannel = computed(() => channels.value.find((c) => c.id === channelId.value))
const isOverview = computed(() => canConfigure.value && tab.value === 'channels')
const channelsLoading = ref(false)
const productLoading = ref(false)
const supportLoading = ref(false)
const channelsError = ref('')
const productError = ref('')
const supportError = ref('')
const ordersError = ref('')
let configRequest = 0
let orderRequest = 0
const products = ref<api.Product[]>([])
const scheduleProduct = ref<api.Product>()
const supports = ref<api.Support[]>([])
const orders = ref<api.TicketOrder[]>([])
const suffix = ref('')
const orderNo = ref('')
const productName = ref('')
const pickupType = ref('')
const page = ref(1)
const loading = ref(false)
const saving = ref(false)
const saveError = ref('')
const dialogOpen = ref(false)
const editing = ref<'channel' | 'product' | 'support'>('channel')
const formRef = ref<FormInstance>()
const form = reactive<Record<string, any>>({})
const priceYuan = ref(0.01)
const required: FormItemRule[] = [
  { required: true, whitespace: true, message: '这里还没有填写，请补充后保存', trigger: 'blur' }
]
const nameRules: FormItemRule[] = [
  { required: true, whitespace: true, message: '请填写一个方便识别的名称', trigger: 'blur' }
]
const appidRules: FormItemRule[] = [
  { required: true, message: '请从微信公众平台复制小程序 AppID', trigger: 'blur' },
  {
    pattern: /^wx[0-9a-fA-F]{16}$/,
    message: '编号应为 wx 开头，后面跟 16 位字母或数字，请完整复制 AppID',
    trigger: 'blur'
  }
]
const imageRules: FormItemRule[] = [
  {
    pattern:
      /^$|^(?:https:\/\/[^\s]+|http:\/\/(?:127\.0\.0\.1|localhost)(?::[0-9]{1,5})?\/admin-api\/infra\/file\/[0-9]+\/get\/[^\s]+)$/,
    message: '请上传图片或填写有效的 HTTPS 图片地址',
    trigger: 'blur'
  }
]
const phoneRules: FormItemRule[] = [
  {
    required: true,
    pattern: /^[+0-9 -]{5,30}$/,
    message: '请填写有效的客服电话，可包含 +、空格和短横线',
    trigger: 'blur'
  }
]
const supportKinds: Record<string, string> = {
  PHONE: '客服电话',
  NATIVE: '微信在线客服'
}
const dialogTitle = computed(
  () =>
    ({
      channel: form.id ? '修改小程序资料' : '添加一个小程序',
      product: form.id ? '修改门票' : '添加一张门票',
      support: form.id ? '修改客服联系方式' : '添加客服联系方式'
    })[editing.value]
)
const channelName = (id: number) => channels.value.find((c) => c.id === id)?.name || '小程序 #' + id
const orderDialogRef = ref<InstanceType<typeof TicketOrderDialog>>()
const canRefundOrder = computed(
  () => checkPermi(['ticket:refund:query']) && checkPermi(['ticket:refund:review'])
)
function openOrder(row: api.TicketOrder, refund = false) {
  const channel = channels.value.find((c) => c.id === row.channelId)
  orderDialogRef.value?.open(
    { ...row, channelName: row.channelName || channel?.name, appid: channel?.appid },
    refund
  )
}
const money = (fen: number) => (fen / 100).toFixed(2)
const statusText = orderStatus
async function loadOrders() {
  const request = ++orderRequest
  loading.value = true
  ordersError.value = ''
  orders.value = []
  try {
    const result = await api.getOrders({
      channelId: channelId.value,
      orderNo: orderNo.value.trim() || undefined,
      productName: productName.value.trim() || undefined,
      suffix: suffix.value.trim().toUpperCase() || undefined,
      pickupType: pickupType.value || undefined,
      page: page.value
    })
    if (request === orderRequest) orders.value = result
  } catch {
    if (request === orderRequest)
      ordersError.value = '订单加载失败，请重试。请勿在未查到订单时确认交票。'
  } finally {
    if (request === orderRequest) loading.value = false
  }
}
async function searchOrders() {
  const value = suffix.value.trim()
  if (value && !(pickupType.value === 'PHONE' ? /^\d{6}$/ : /^\d{5}[\dXx]$/).test(value)) {
    ElMessage.warning('请输入完整的后六位；手机号只填数字，身份证末位可以是 X。')
    return
  }
  page.value = 1
  await loadOrders()
}
async function turnPage(delta: number) {
  page.value += delta
  await loadOrders()
}
async function loadChannelData() {
  const request = ++configRequest
  const id = channelId.value
  products.value = []
  supports.value = []
  productError.value = ''
  supportError.value = ''
  productLoading.value = !!id
  supportLoading.value = !!id
  page.value = 1
  const ordersTask = loadOrders()
  if (!id || !canConfigure.value) {
    productLoading.value = false
    supportLoading.value = false
    await ordersTask
    return
  }
  const productTask = (async () => {
    try {
      const result = await api.getProducts(id)
      if (request === configRequest) products.value = result
    } catch {
      if (request === configRequest)
        productError.value = '门票信息加载失败，请重试；客服和订单可单独使用。'
    } finally {
      if (request === configRequest) productLoading.value = false
    }
  })()
  const supportTask = (async () => {
    try {
      const result = await api.getSupports(id)
      if (request === configRequest) supports.value = result
    } catch {
      if (request === configRequest)
        supportError.value = '客服信息加载失败，请重试；门票和订单可单独使用。'
    } finally {
      if (request === configRequest) supportLoading.value = false
    }
  })()
  await Promise.all([productTask, supportTask, ordersTask])
}
async function loadChannels() {
  channelsLoading.value = true
  channelsError.value = ''
  try {
    channels.value = await api.getChannels()
    if (channelId.value && !channels.value.some((c) => c.id === channelId.value)) {
      clearWorkspace()
      tab.value = 'channels'
    }
  } catch {
    channelsError.value = '小程序列表加载失败，请检查网络后重试。'
  } finally {
    channelsLoading.value = false
  }
}
async function resetSearch() {
  orderNo.value = ''
  productName.value = ''
  suffix.value = ''
  pickupType.value = ''
  await searchOrders()
}
function clearWorkspace() {
  scheduleProduct.value = undefined
  ++configRequest
  ++orderRequest
  channelId.value = undefined
  products.value = []
  supports.value = []
  orders.value = []
  productLoading.value = false
  supportLoading.value = false
  loading.value = false
  productError.value = ''
  supportError.value = ''
  ordersError.value = ''
  orderNo.value = ''
  productName.value = ''
  suffix.value = ''
  pickupType.value = ''
  page.value = 1
}
function showAllReports() {
  if (saving.value || !canConfigure.value) return
  clearWorkspace()
  tab.value = 'reports'
}
function showAllRefunds() {
  if (saving.value) return
  clearWorkspace()
  tab.value = 'refunds'
}
function showApps() {
  if (saving.value || !canConfigure.value) return
  clearWorkspace()
  tab.value = 'channels'
}
function showAllUsers() {
  if (saving.value || !canConfigure.value) return
  clearWorkspace()
  tab.value = 'users'
}
async function showAllOrders() {
  if (saving.value || !canConfigure.value) return
  clearWorkspace()
  tab.value = 'orders'
  await loadOrders()
}
async function manageChannel(id: number, target: string = 'products') {
  if (saving.value || !canConfigure.value || !channels.value.some((c) => c.id === id)) return
  if (tab.value === 'agreements' && agreementsRef.value && !(await agreementsRef.value.leave())) return
  clearWorkspace()
  channelId.value = id
  tab.value = target
  await loadChannelData()
}
function normalizeChannelAppid() {
  form.appid = form.appid?.trim()
}
function changeSupportKind() {
  form.value = ''
  formRef.value?.clearValidate('value')
}
function closeDialog(done: () => void) {
  if (!saving.value) done()
}
function open(kind: typeof editing.value, data: Record<string, any>) {
  saveError.value = ''
  editing.value = kind
  Object.keys(form).forEach((key) => delete form[key])
  Object.assign(form, data)
  dialogOpen.value = true
}
function editChannel(row?: api.Channel) {
  open(
    'channel',
    row
      ? { ...row }
      : {
          name: '',
          appid: '',
          bannerUrl: '',
          themeColor: '#59cea3',
          enabled: false
        }
  )
}
function editProduct(row?: api.Product) {
  if (!channelId.value) return
  priceYuan.value = row ? row.price / 100 : 0.01
  open(
    'product',
    row
      ? { ...row }
      : {
          channelId: channelId.value,
          name: '',
          coverUrl: '',
          description: '',
          sessionLabel: '选择日期与场次',
          scheduled: true,
          areaName: '',
          unit: '张',
          adultCount: 1,
          discountCount: 0,
          eligibility: '',
          experience: '',
          stock: 0,
          enabled: false
        }
  )
}
function editSupport(row?: api.Support) {
  if (!channelId.value) return
  open(
    'support',
    row
      ? { ...row }
      : {
          channelId: channelId.value,
          name: '',
          kind: 'PHONE',
          value: '',
          sortOrder: 0,
          enabled: true
        }
  )
}
async function save() {
  if (saving.value) return
  saveError.value = ''
  if (editing.value === 'channel') normalizeChannelAppid()
  try {
    if (!(await formRef.value?.validate())) return
  } catch {
    ElMessage.warning('还有信息需要补充，请按表单中的提示修改。')
    return
  }
  if (
    editing.value === 'product' &&
    (!Number.isFinite(priceYuan.value) ||
      priceYuan.value < 0.01 ||
      !Number.isInteger(form.stock) ||
      form.stock < (form.held || 0) + (form.sold || 0))
  ) {
    ElMessage.warning('请填写有效售价和总库存，库存不能少于已售出与付款中暂占的数量。')
    return
  }
  saving.value = true
  let nextCalendarId: number | undefined
  try {
    if (editing.value === 'channel') {
      const isNew = !form.id
      // Only operating details belong in this form. Preserve internal links on the server.
      const id = await api.saveChannel({
        id: form.id,
        name: form.name.trim(),
        appid: form.appid,
        bannerUrl: form.bannerUrl,
        themeColor: form.themeColor,
        enabled: form.enabled
      } as api.Channel)
      if (isNew) {
        clearWorkspace()
        channelId.value = id
        tab.value = 'products'
      }
      await loadChannels()
    }
    if (editing.value === 'product') {
      const id = await api.saveProduct({
        ...form,
        sessionLabel: form.scheduled ? '选择日期与场次' : form.sessionLabel,
        price: Math.round(priceYuan.value * 100)
      } as api.Product)
      if (form.scheduled && !form.id) nextCalendarId = id
    }
    if (editing.value === 'support')
      await api.saveSupport({
        ...form,
        value: form.kind === 'NATIVE' ? '' : form.value.trim()
      } as api.Support)
    dialogOpen.value = false
    ElMessage.success(
      editing.value === 'channel'
        ? '小程序资料已保存，接下来准备门票和客服'
        : editing.value === 'product'
          ? form.enabled
            ? '门票已保存并上架'
            : '门票已保存，暂未上架'
          : '客服联系方式已保存'
    )
    if (!isOverview.value) await loadChannelData()
    if (nextCalendarId) scheduleProduct.value = products.value.find((p) => p.id === nextCalendarId)
  } catch (error) {
    const reason =
      typeof error === 'string'
        ? error
        : error && typeof error === 'object' && 'message' in error
          ? String(error.message)
          : ''
    saveError.value =
      editing.value === 'channel' && /请求参数不正确.*不能为空/.test(reason)
        ? '后台仍要求旧版配置字段，请重新启动项目加载新版后台后再保存。'
        : /timeout/i.test(reason)
          ? '保存请求超时，请检查网络和后台服务。重新提交前请先确认列表中是否已保存。'
          : reason === 'Network Error'
            ? '暂时连接不到后台，请检查后台是否已启动。'
            : reason && reason !== 'error'
              ? reason
              : '保存未完成，请检查后台连接后重试。'
  } finally {
    saving.value = false
  }
}
onMounted(async () => {
  await loadPaymentMode()
  if (canConfigure.value) {
    tab.value = 'channels'
    await loadChannels()
    if (ticketSections.has(String(route.query.view))) await navigateMenu(String(route.query.view))
  } else if (canPaymentConfigure.value) {
    tab.value = 'payments'
  } else {
    await loadOrders()
  }
})
registerTicketNavigation(navigateMenu)
watch(
  tab,
  (value) => {
    if (ticketSections.has(value)) ticketSection.value = value as TicketSection
  },
  { immediate: true }
)
watch(
  () => route.query.view,
  async (value) => {
    if (
      (route.path === '/tickets' || route.name === 'TicketWorkbench') &&
      ticketSections.has(String(value))
    )
      await navigateMenu(String(value))
  }
)
onBeforeRouteLeave(async () => {
  if (goodsEditing.value) return !!(await goodsManagerRef.value?.leaveEditor())
  return true
})
onBeforeUnmount(() => registerTicketNavigation(undefined))
</script>

<style scoped>
.payment-mode-note {
  margin-bottom: 20px;
}
.save-error {
  margin-bottom: 18px;
}
.business-steps {
  margin-top: 22px;
  margin-bottom: 8px;
  padding: 18px;
  border: 1px solid #e3f6ef;
  border-radius: 12px;
  background: #f9fdfc;
}
.business-steps-heading {
  display: flex;
  justify-content: space-between;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  margin-bottom: 14px;
}
.business-steps-heading strong {
  font-size: 14px;
  color: #358065;
  font-weight: 600;
}
.business-steps-heading > span {
  font-size: 12px;
  color: #7cae9c;
}
.business-step-list {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
}
.business-step-list button {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 14px;
  text-align: left;
  border: 1px solid #e1f5ee;
  border-radius: 9px;
  background: #fff;
  color: #397962;
  font: inherit;
  cursor: pointer;
}
.business-step-list button:hover {
  border-color: #a5e4cd;
}
.business-step-list button:focus-visible {
  outline: 2px solid #60d0a7;
  outline-offset: 2px;
}
.business-step-list button:disabled {
  opacity: 0.6;
  cursor: default;
}
.business-step-list b {
  display: grid;
  flex-shrink: 0;
  place-items: center;
  width: 30px;
  height: 30px;
  background: #f1fbf7;
  border-radius: 8px;
  color: #55c59c;
  font-size: 13px;
}
.business-step-list strong {
  display: block;
  font-size: 13px;
  font-weight: 500;
}
.business-step-list small {
  display: block;
  margin-top: 6px;
  font-size: 12px;
  line-height: 1.6;
  color: #8ab0a2;
}
.business-step-list svg {
  flex-shrink: 0;
  width: 14px;
  height: 14px;
  margin-left: auto;
  color: #90bead;
}
@media (max-width: 900px) {
  .business-step-list {
    grid-template-columns: 1fr;
  }
}
.workspace-breadcrumb {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
  margin-bottom: 24px;
  font-size: 13px;
  color: #89ac9f;
}
.workspace-breadcrumb > svg {
  width: 12px;
  height: 12px;
}
.workspace-breadcrumb strong {
  color: #38735d;
  font-weight: 500;
}
.workspace-breadcrumb .el-button {
  margin-right: 10px;
  border-radius: 8px;
}
.header-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  flex-shrink: 0;
}
.header-actions .el-button {
  margin: 0;
  border-radius: 10px;
}
.app-overview-banner {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 24px;
  padding: 26px 30px;
  margin-bottom: 24px;
  background: radial-gradient(ellipse at 95% 0%, #2b8f6a, #184f3b 65%);
  border-radius: 16px;
  color: white;
}
.overview-kicker {
  font-size: 12px;
  color: #abe6d0;
  letter-spacing: 2px;
}
.app-overview-banner h2 {
  font-size: 22px;
  font-weight: 600;
  margin: 12px 0;
}
.app-overview-banner p {
  color: #b3e1d0;
  font-size: 13px;
  line-height: 1.8;
  margin: 0;
}
.overview-steps {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 14px;
  flex-shrink: 0;
  font-size: 12px;
  color: #d2f2e6;
}
.overview-steps b {
  display: block;
  font-size: 23px;
  font-weight: 500;
  color: #a8e5cf;
  margin-bottom: 8px;
}
.overview-steps svg {
  width: 14px;
  color: #76c1a6;
}
.app-overview :deep(.el-tabs__header) {
  display: none;
}
.app-features {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin: 24px 0;
}
.app-features span {
  padding: 5px 9px;
  font-size: 11px;
  color: #83aa9c;
  background: #f4fcf9;
  border-radius: 5px;
}
.channel-entry {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 13px 16px;
  border: 1px solid #e6f7f1;
  border-radius: 9px;
  background: #f3fcf9;
  color: #4dca9c;
  font-size: 13px;
  font-weight: 500;
}
.channel-entry svg {
  width: 15px;
  height: 15px;
  transition: transform 0.15s ease;
}
.channel-card:hover {
  border-color: #ade6d1;
  box-shadow: 0 10px 26px #28856310;
}
.channel-card:hover .channel-entry svg {
  transform: translateX(3px);
}
.channel-card:focus-visible {
  outline: 2px solid #59cea3;
  outline-offset: 4px;
}
.channel-card[aria-disabled='true'] {
  cursor: wait;
  opacity: 0.65;
}
@media (max-width: 1200px) {
  .app-overview-banner {
    align-items: flex-start;
    flex-direction: column;
  }
  .overview-steps b {
    display: inline;
    font-size: 14px;
    margin-right: 8px;
  }
}
@media (max-width: 640px) {
  .app-overview-banner {
    padding: 22px;
  }
  .workspace-breadcrumb > span {
    display: none;
  }
  .overview-steps {
    gap: 8px;
    font-size: 11px;
  }
  .header-actions {
    width: 100%;
  }
}
.friendly-dialog {
  display: flex;
  flex-direction: column;
  margin: 32px auto;
  max-height: calc(100vh - 64px);
}
.friendly-dialog :deep(.el-dialog__body) {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding-right: 8px;
}
.friendly-dialog :deep(.el-dialog__header),
.friendly-dialog :deep(.el-dialog__footer) {
  flex-shrink: 0;
}
.friendly-dialog :deep(.el-dialog__footer) {
  border-top: 1px solid #edf7f3;
  padding-top: 18px;
  margin-top: 10px;
}
.ticket-workbench {
  color: #204c3c;
  max-width: 1600px;
  margin: 0 auto;
  padding: 8px 4px 24px;
}
.merchant-summary {
  margin-bottom: 22px;
  padding: 18px 20px;
  border: 1px solid #dff5ed;
  border-radius: 10px;
  background: #f7fcfa;
}
.merchant-summary > div {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 14px;
}
.merchant-summary strong {
  font-size: 14px;
  font-weight: 600;
  color: #34775e;
}
.merchant-summary p {
  margin: 12px 0 8px;
  font-size: 13px;
  line-height: 1.8;
  color: #5c9681;
}
.merchant-summary > span {
  font-size: 12px;
  line-height: 1.8;
  color: #87afa0;
}
.eyebrow {
  display: block;
  color: #569e84;
  font-size: 13px;
  letter-spacing: 1px;
  margin-bottom: 10px;
}
h1 {
  font-size: 28px;
  line-height: 1.4;
  margin: 0;
  font-weight: 650;
  letter-spacing: -0.5px;
}
.ticket-header p {
  font-size: 14px;
  margin: 10px 0 0;
  line-height: 1.7;
}
.ticket-header > .el-button {
  border-radius: 10px;
  padding: 0 22px;
  flex-shrink: 0;
}
.getting-started {
  background: linear-gradient(120deg, #144131, #1f684d);
  border: 1px solid #237758;
  border-radius: 16px;
  padding: 22px 26px;
  color: #fff;
  margin-bottom: 22px;
  box-shadow: 0 8px 24px #1441310a;
}
.getting-started > strong {
  font-size: 16px;
  font-weight: 600;
}
.setup-caption {
  float: right;
  color: #a8ddca;
  font-size: 12px;
  line-height: 24px;
}
.setup-steps {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 20px;
  margin-top: 20px;
}
.setup-steps button {
  font: inherit;
  text-align: left;
  color: inherit;
  background: #ffffff07;
  border: 1px solid #92dec220;
  border-radius: 10px;
  padding: 16px;
  display: flex;
  align-items: center;
  gap: 14px;
  cursor: pointer;
}
.setup-steps button:hover {
  background: #a6e5ce1a;
  border-color: #a6e5ce55;
}
.setup-steps button:focus-visible {
  outline: 2px solid #bbebd9;
  outline-offset: 3px;
}
.step-number {
  display: grid;
  place-items: center;
  width: 32px;
  height: 32px;
  flex-shrink: 0;
  background: #ace6d116;
  border: 1px solid #ace6d138;
  border-radius: 9px;
  color: #c0ecdc;
  font-size: 15px;
}
.setup-steps b {
  font-size: 14px;
  font-weight: 500;
  display: block;
}
.setup-steps small {
  color: #a8ddca;
  font-size: 12px;
  display: block;
  margin-top: 6px;
}
.setup-steps svg {
  width: 15px;
  margin-left: auto;
  color: #90d5bc;
  flex-shrink: 0;
}
.workspace {
  border: 1px solid #e3f2ec;
  border-radius: 16px;
  background: var(--el-bg-color, #fff);
  overflow: hidden;
  padding: 0 24px 24px;
  min-height: 420px;
}
.scope-bar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 14px;
  padding: 20px 0;
  border-bottom: 1px solid #edf7f3;
}
.scope-label {
  font-size: 13px;
  color: #50806e;
  padding-left: 14px;
  position: relative;
}
.scope-label::before {
  content: '';
  position: absolute;
  top: 6px;
  left: 0;
  background: #70d4af;
  width: 7px;
  height: 7px;
  border-radius: 50%;
  box-shadow: 0 0 0 4px #70d4af12;
}
.scope-help {
  font-size: 12px;
  color: #83a699;
}
.workspace :deep(.el-tabs__header) {
  margin-bottom: 0;
}
.workspace :deep(.el-tabs__item) {
  height: 60px;
  font-size: 14px;
}
.workspace :deep(.el-tabs__nav-wrap::after) {
  height: 1px;
  background: #edf7f3;
}
.section-heading {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16px;
  margin: 24px 0;
}
.section-heading h2 {
  margin: 0;
  font-size: 18px;
  font-weight: 600;
}
.section-heading p {
  font-size: 13px;
  margin: 6px 0 0;
  color: #7ca395;
  line-height: 1.7;
}
.number-label {
  background: #f1fbf7;
  border-radius: 6px;
  font-size: 12px;
  padding: 2px 8px;
  color: #45ba8f;
  margin-left: 6px;
  vertical-align: middle;
}
.empty-panel {
  text-align: center;
  padding: 44px 16px 52px;
  border: 1px dashed #dff4ec;
  background: linear-gradient(180deg, #fafdfc, #fff);
  border-radius: 12px;
}
.empty-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 68px;
  height: 68px;
  background: #effaf6;
  border: 1px solid #e3f7f0;
  color: #63d1a9;
  border-radius: 20px;
  margin: 0 auto 18px;
}
.empty-icon svg {
  width: 32px;
  height: 32px;
}
.empty-panel h3 {
  font-size: 19px;
  margin: 0 0 12px;
  font-weight: 600;
}
.empty-panel p {
  margin: 0 0 24px;
  color: #7ca395;
  font-size: 13px;
  line-height: 1.8;
}
.empty-panel > small {
  display: block;
  margin-top: 18px;
  color: #8eb0a4;
  font-size: 12px;
}
.empty-panel .el-button {
  border-radius: 8px;
}
.channel-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 20px;
}
.channel-card {
  border: 1px solid #e1f4ed;
  border-radius: 12px;
  padding: 22px;
  background: #fff;
  cursor: pointer;
  transition:
    border-color 0.15s ease,
    box-shadow 0.15s ease;
}
.current-card {
  border-color: #94dfc4;
  box-shadow: 0 0 0 2px #77d7b40a;
}
.channel-card-heading {
  display: flex;
  align-items: center;
  gap: 12px;
}
.app-avatar {
  display: grid;
  place-items: center;
  background: linear-gradient(135deg, #eefaf6, #e2f6ef);
  color: #3dc392;
  font-weight: 600;
  font-size: 22px;
  width: 48px;
  height: 48px;
  border-radius: 13px;
  flex-shrink: 0;
}
.channel-card-name {
  min-width: 0;
  flex: 1;
}
.channel-card-name h3 {
  font-size: 16px;
  margin: 0 0 8px;
  word-break: break-all;
}
.channel-card-name span {
  font-size: 12px;
  color: #8baca0;
}
.app-identifier {
  margin: 24px 0;
  display: flex;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 10px;
  font-size: 12px;
  color: #91b5a8;
}
.app-identifier code {
  color: #6b9787;
}
.channel-actions {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}
.channel-actions .el-button {
  margin: 0;
}
.card-footer {
  border-top: 1px solid #edf7f3;
  margin-top: 20px;
  padding-top: 14px;
  display: flex;
  justify-content: space-between;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
  font-size: 12px;
  color: #91b5a8;
}
.inline-note {
  background: #f6fcfa;
  border-radius: 8px;
  padding: 12px 16px;
  font-size: 12px;
  line-height: 1.8;
  color: #69a690;
  margin-bottom: 18px;
}
.inline-note b {
  font-weight: 500;
  color: #379e78;
}
.workspace :deep(.el-table) {
  margin-top: 18px;
}
.table-empty {
  padding: 24px 12px;
  line-height: 1.7;
}
.table-empty strong {
  color: #6c9b8a;
  font-size: 14px;
  font-weight: 500;
}
.table-empty p {
  font-size: 12px;
  color: #92b3a7;
  margin: 8px 0 0;
}
.dialog-context {
  border-radius: 8px;
  background: #f5fcf9;
  padding: 12px 16px;
  line-height: 1.8;
  color: #619f88;
  font-size: 13px;
  margin-bottom: 24px;
}
.field-help {
  font-size: 12px;
  color: #87a89c;
  line-height: 1.8;
  margin-top: 7px;
  width: 100%;
}
.friendly-form :deep(.el-form-item__label) {
  font-weight: 500;
  color: #3c6858;
}
.friendly-form :deep(.upload-empty svg) {
  width: 28px;
  height: 28px;
  margin-bottom: 5px;
}
.image-url {
  margin-top: 10px;
}
@media (max-width: 1000px) {
  .channel-grid {
    grid-template-columns: 1fr;
  }
  .setup-caption {
    float: none;
    display: block;
    margin-top: 8px;
  }
  .setup-steps {
    gap: 10px;
  }
  .setup-steps button {
    padding: 12px;
    gap: 10px;
  }
  .scope-help {
    flex-basis: 100%;
  }
}
@media (max-width: 640px) {
  h1 {
    font-size: 23px;
  }
  .getting-started {
    padding: 20px;
  }
  .setup-steps {
    grid-template-columns: 1fr;
  }
  .workspace {
    padding: 0 16px 20px;
  }
  .scope-bar {
    align-items: stretch;
    flex-direction: column;
  }
  .section-heading {
    align-items: flex-start;
    flex-direction: column;
  }
  .channel-card {
    padding: 16px;
  }
  .channel-card-heading {
    flex-wrap: wrap;
  }
  .channel-card-name span {
    line-height: 1.7;
  }
  .empty-panel {
    padding: 30px 14px;
  }
}
.ticket-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 24px;
  margin-bottom: 20px;
}
.ticket-header h2 {
  margin: 0 0 8px;
}
.ticket-header p,
small {
  color: #648b7d;
}
.channel-select {
  width: 280px;
}
.pager {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 16px;
  margin-top: 20px;
}
@media (max-width: 640px) {
  .ticket-header {
    flex-direction: column;
    align-items: stretch;
  }
  .channel-select {
    width: 100%;
  }
}

.ticket-workbench.editor-active > .ticket-header,
.ticket-workbench.editor-active > .workspace-breadcrumb,
.ticket-workbench.editor-active > .workspace > .channel-selector {
  display: none;
}
.workspace :deep(.el-tabs__header) {
  display: none;
}
.workspace :deep(.price-tabs > .el-tabs__header) {
  display: block;
}
.ticket-workbench.editor-active > .workspace {
  padding: 0;
  background: transparent;
  border: 0;
  box-shadow: none;
}
.ticket-workbench.editor-active > .workspace :deep(.el-tabs__content) {
  padding: 0;
}
.ticket-workbench.editor-active > .workspace :deep(.el-tab-pane) {
  padding: 0;
}
.channel-settings-button {
  margin-left: auto;
}
.channel-selector {
  border: 1px solid #e7f5f0;
  background: #fff;
  border-radius: 10px;
  padding: 14px 18px;
  margin-bottom: 22px;
}
.workspace-breadcrumb {
  font-size: 12px;
  color: #8caa9f;
  margin-bottom: 14px;
}
.workspace-breadcrumb strong {
  font-weight: 500;
  color: #588172;
}
.workspace {
  box-shadow: none;
}
.ticket-workbench .el-empty {
  padding: 46px 20px;
}
.ticket-workbench :deep(.el-button) {
  transition:
    background 0.15s,
    border-color 0.15s,
    color 0.15s;
}
.ticket-workbench :deep(.el-button:focus-visible) {
  outline: 2px solid #b1e8d4;
  outline-offset: 2px;
}
@media (max-width: 700px) {
  .channel-selector {
    padding: 12px;
    gap: 10px;
    flex-wrap: wrap;
  }
  .channel-settings-button {
    margin-left: 0;
  }
}
.workspace :deep(.el-tabs__content) {
  overflow: visible;
}

.overview-metrics {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 16px;
  margin: 0 0 24px;
}
.overview-metrics > div,
.overview-metrics > button {
  padding: 20px 24px;
  border: 1px solid var(--el-border-color-light);
  border-radius: 12px;
  background: var(--el-bg-color);
  text-align: left;
  color: var(--el-text-color-primary);
  font: inherit;
}
.overview-metrics span {
  font-size: 13px;
  color: var(--el-text-color-regular);
}
.overview-metrics strong {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 12px 0 8px;
  font-size: 28px;
  font-weight: 650;
  font-variant-numeric: tabular-nums;
}
.overview-metrics small {
  font-size: 12px;
  font-weight: 400;
  color: var(--el-text-color-secondary);
}
.overview-metrics p {
  font-size: 12px;
  line-height: 1.6;
  color: var(--el-text-color-secondary);
  margin: 0;
}
.overview-metrics button {
  cursor: pointer;
  background: var(--el-color-primary-light-9);
  border-color: var(--el-color-primary-light-8);
}
.overview-metrics button strong {
  color: var(--el-color-primary);
  font-size: 16px;
  margin-top: 19px;
}
.overview-metrics svg {
  width: 16px;
  height: 16px;
}
.overview-metrics button:focus-visible {
  outline: 2px solid var(--el-color-primary);
  outline-offset: 3px;
}
.channel-selector {
  border: 1px solid var(--el-border-color-light);
  border-radius: 10px;
  padding: 16px 20px;
  background: var(--el-fill-color-light);
}
.channel-grid {
  grid-template-columns: repeat(auto-fill, minmax(min(100%, 320px), 1fr));
  align-items: stretch;
  gap: 20px;
}
.channel-card {
  display: flex;
  flex-direction: column;
}
.channel-card .channel-entry {
  margin-top: auto;
}
.app-features {
  justify-content: space-between;
  align-items: center;
  margin: 18px 0;
}
.app-features > span {
  background: transparent;
  padding: 0;
}
@media (max-width: 1100px) {
  .overview-metrics {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
@media (max-width: 640px) {
  .overview-metrics {
    gap: 10px;
  }
  .overview-metrics > div,
  .overview-metrics > button {
    padding: 16px;
  }
  .overview-metrics strong {
    font-size: 24px;
  }
  .overview-metrics button strong {
    font-size: 14px;
  }
}

/* Dense management view for dozens of mini-programs. */
.compact-overview .compact-app-header {
  margin: 0 0 16px;
  padding: 0;
  align-items: center;
  gap: 16px;
}
.compact-overview .app-title-line {
  display: flex;
  align-items: center;
  gap: 18px;
  flex-wrap: wrap;
}
.compact-overview .app-title-line h1 {
  font-size: 22px;
  line-height: 1.4;
  margin: 0;
  color: #214c3e;
}
.compact-overview .app-title-line > span {
  font-size: 13px;
  color: #8aa298;
}
.compact-overview .app-title-line .enabled-count {
  color: #16835f;
}
.compact-overview .header-actions {
  gap: 10px;
}
.compact-overview .header-actions .el-button {
  margin: 0;
}
.compact-overview .workspace.app-overview {
  min-height: 0;
  padding: 18px 20px;
  border-radius: 12px;
}
.apps-toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 16px;
  flex-wrap: wrap;
}
.apps-search {
  width: 300px;
  max-width: 100%;
}
.apps-status {
  width: 126px;
}
.apps-result-count {
  margin-left: auto;
  font-size: 12px;
  color: #8aa298;
}
.apps-table {
  --el-table-header-bg-color: #f4f8f6;
  --el-table-header-text-color: #6c897e;
  --el-table-border-color: #e8f0ec;
}
.apps-table :deep(.el-table__cell) {
  padding: 12px 0;
}
.apps-table :deep(.cell) {
  font-size: 13px;
  line-height: 22px;
}
.apps-table .app-name-link {
  max-width: 100%;
  height: auto;
  font-size: 14px;
  font-weight: 600;
  white-space: normal;
  text-align: left;
  line-height: 1.5;
}
.app-row-actions {
  display: flex;
  align-items: center;
  gap: 14px;
  flex-wrap: wrap;
}
.app-row-actions .el-button {
  margin: 0;
  font-size: 13px;
}
.apps-pagination {
  display: flex;
  justify-content: flex-end;
  padding-top: 16px;
  overflow-x: auto;
}
@media (max-width: 800px) {
  .compact-overview .compact-app-header {
    align-items: flex-start;
    flex-direction: column;
  }
  .compact-overview .workspace.app-overview {
    min-height: 0;
    padding: 12px;
  }
  .apps-search {
    flex: 1;
    min-width: 180px;
  }
  .apps-result-count {
    display: none;
  }
}

/* Compact order workspace. */
.orders-active .workspace {
  padding: 18px 20px 16px;
}
.orders-active .section-heading {
  margin: 0 0 16px;
  align-items: center;
}
.orders-active .section-heading h2 {
  font-size: 18px;
  line-height: 1.4;
  margin: 0;
  color: #263b33;
  font-weight: 600;
}
.orders-active .section-heading p {
  margin: 5px 0 0;
  font-size: 12px;
  line-height: 1.5;
  color: #87928c;
}
.orders-active .order-filters {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  align-items: center;
  padding: 12px 14px;
  background: #f7f9f8;
  border-radius: 8px;
  margin-bottom: 16px;
}
.orders-active .order-filters :deep(.el-form-item) {
  margin: 0;
}
.orders-active .order-filters :deep(.el-form-item__label) {
  font-size: 13px;
  color: #68766e;
}
.orders-active .order-filters :deep(.el-input) {
  width: 210px;
}
.orders-active .order-filters :deep(.el-button) {
  height: 32px;
  padding: 8px 14px;
  font-size: 13px;
}
.orders-active .workspace :deep(.el-table) {
  margin-top: 0;
  font-size: 13px;
  color: #435149;
  --el-table-header-bg-color: #f5f7f6;
  --el-table-header-text-color: #78857d;
  --el-table-border-color: #edf0ed;
  --el-table-row-hover-bg-color: #f7faf8;
}
.orders-active :deep(.el-table th.el-table__cell) {
  padding: 10px 0;
  font-size: 12px;
  font-weight: 500;
}
.orders-active :deep(.el-table td.el-table__cell) {
  padding: 10px 0;
}
.orders-active :deep(.el-table .cell) {
  padding: 0 12px;
  line-height: 1.55;
  word-break: normal;
}
.orders-active :deep(.order-product-cell .cell) {
  color: #35463c;
}
.orders-active :deep(.order-product-cell small) {
  display: inline-block;
  margin-top: 4px;
  color: #8b958e;
  font-size: 12px;
}
.orders-active :deep(.order-id-cell) {
  overflow-wrap: anywhere;
  user-select: text;
  font-size: 12px;
  color: #87928b;
  font-variant-numeric: tabular-nums;
}
.order-amount {
  display: block;
  font-size: 14px;
  font-weight: 600;
  color: #35483c;
  font-variant-numeric: tabular-nums;
}
.order-meta {
  display: block;
  font-size: 11px;
  color: #8a958d;
  margin-top: 4px;
}
.orders-active :deep(.el-tag) {
  font-size: 11px;
  height: 23px;
  padding: 0 7px;
  border: 0;
}
.orders-active :deep(.visitor-info) {
  gap: 1px;
  line-height: 1.5;
  font-size: 13px;
}
.orders-active :deep(.visitor-info small) {
  font-size: 11px;
  color: #7e8a81;
  font-variant-numeric: tabular-nums;
}
.orders-active :deep(.el-table .el-button) {
  font-size: 12px;
}
.orders-active .pager {
  margin-top: 16px;
  font-size: 12px;
}
.orders-active .channel-selector {
  padding: 12px 14px;
  margin-bottom: 18px;
}

/* Shared density for business pages: one slim context bar and a compact workspace. */
.business-compact {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  column-gap: 16px;
  row-gap: 10px;
  align-items: center;
}
.business-compact > .payment-mode-note {
  grid-column: 2;
  grid-row: 1;
  margin: 0 !important;
  padding: 4px 10px;
  min-height: 28px;
  width: auto;
  border-radius: 5px;
}
.business-compact > .payment-mode-note :deep(.el-alert__title) {
  font-size: 11px;
  line-height: 18px;
  font-weight: 400;
}
.business-compact > .payment-mode-note :deep(.el-alert__icon) {
  font-size: 13px;
  width: 13px;
}
.business-compact > .workspace-breadcrumb {
  grid-column: 1;
  grid-row: 1;
  margin: 0;
  min-height: 28px;
}
.business-compact > .workspace-breadcrumb .el-button {
  height: 28px;
  padding: 0 4px;
  background: transparent;
  border: 0;
  font-size: 12px;
  color: #78877e;
}
.business-compact > .workspace {
  grid-column: 1 / -1;
  min-width: 0;
  min-height: 300px;
  padding: 14px 18px 16px;
  border: 1px solid #e8eeea;
  border-radius: 8px;
}
.business-compact .channel-selector {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  background: transparent;
  border: 0;
  border-bottom: 1px solid #edf0ed;
  border-radius: 0;
  padding: 0 0 12px;
  margin: 0 0 14px;
  font-size: 12px;
  color: #7c8980;
  min-height: 32px;
}
.business-compact .channel-selector :deep(.el-select) {
  width: 220px !important;
}
.business-compact .channel-selector :deep(.el-select__wrapper) {
  min-height: 30px;
  font-size: 12px;
}
.business-compact .channel-selector > span:last-of-type {
  font-size: 12px;
  color: #849187;
}
.business-compact .workspace :deep(.el-tabs__content) {
  padding: 0;
}
.business-compact .section-heading {
  margin: 0 0 12px;
  gap: 12px;
}
.business-compact .section-heading h2 {
  font-size: 17px;
  margin: 0;
  line-height: 28px;
  color: #304238;
}
.business-compact .section-heading p {
  margin: 2px 0 0;
  font-size: 12px;
  line-height: 18px;
}
.business-compact.orders-active .section-heading p {
  display: none;
}
.business-compact .order-filters {
  padding: 8px 10px;
  margin: 0 0 12px;
  gap: 8px;
  border-radius: 6px;
}
.business-compact :deep(.refund-heading) {
  margin: 0 0 12px;
}
.business-compact :deep(.refund-heading h2) {
  font-size: 17px;
  margin: 0;
  line-height: 28px;
  color: #304238;
}
.business-compact :deep(.refund-heading p) {
  margin: 2px 0 0;
  font-size: 12px;
}
.business-compact :deep(.refund-filters) {
  margin: 10px 0;
  gap: 10px;
}
.business-compact :deep(.refund-tabs .el-tabs__item) {
  height: 34px;
  font-size: 13px;
}
.business-compact :deep(.el-table) {
  font-size: 13px;
  --el-table-header-bg-color: #f5f7f6;
  --el-table-header-text-color: #78857d;
  --el-table-border-color: #edf0ed;
  color: #435149;
}
.business-compact :deep(.el-table td.el-table__cell),
.business-compact :deep(.el-table th.el-table__cell) {
  padding: 9px 0;
}
.business-compact :deep(.el-table .cell) {
  line-height: 1.5;
}
.business-compact :deep(.el-form-item) {
  margin-bottom: 16px;
}
.business-compact .order-filters :deep(.el-form-item) {
  margin: 0;
}
.business-compact :deep(.subline) {
  margin-top: 3px;
  font-size: 11px;
}
@media (max-width: 760px) {
  .business-compact {
    grid-template-columns: 1fr;
    gap: 8px;
  }
  .business-compact > .payment-mode-note {
    grid-column: 1;
    grid-row: 2;
    justify-self: start;
  }
  .business-compact > .workspace {
    padding: 12px;
  }
  .business-compact .channel-selector :deep(.el-select) {
    width: 190px !important;
  }
}
.order-quantity {
  display: inline-block;
  margin-top: 5px;
  font-size: 13px;
  color: #78857d;
  line-height: 1.5;
}
.order-quantity.multiple-tickets {
  padding: 2px 9px;
  border-radius: 5px;
  background: #fff0df;
  color: #b85d13;
  font-size: 19px;
  font-weight: 700;
  line-height: 1.4;
}
.order-mobile {
  font-size: 14px;
  font-weight: 500;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}
</style>
