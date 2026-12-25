import request from '@/config/axios'

export interface GoodsDimension {
  name: string
  values: string[]
}
export interface GoodsVariant {
  id?: number
  values: string[]
  price: number
  stock: number
  enabled: boolean
  unit: string
  adultCount: number
  discountCount: number
  eligibility: string
}
export interface Goods {
  saleFromPrice?: number | null
  differentPrices?: number
  id?: number
  channelId: number
  name: string
  coverUrl: string
  mapUrl?: string
  seatMapUrl?: string
  salesText?: string
  description: string
  dimensions: GoodsDimension[]
  variants: GoodsVariant[]
  enabled: boolean
}
export interface GoodsSave extends Goods {
  startDate: string
  endDate: string
  cutoffMinutes: number
  applySchedule: boolean
  overwrite: boolean
}
export const getGoods = (channelId: number) =>
  request.get<Goods[]>({ url: '/ticket/goods/list', params: { channelId } })
export const saveGoods = (data: GoodsSave) =>
  request.post<number>({ url: '/ticket/goods/save', data, inlineBusinessError: true })

export interface PriceScope {
  channelId: number
  goodsId: number
  startDate: string
  endDate: string
}
export interface PriceChange {
  scheduleId: number
  productId: number
  date: string
  time: string
  oldPrice: number
  targetPrice: number
}
export const previewPrices = (params: PriceScope) =>
  request.get<PriceChange[]>({ url: '/ticket/goods/price-preview', params, inlineBusinessError: true })
export const syncPrices = (data: PriceScope & { changes: PriceChange[] }) =>
  request.post<number>({ url: '/ticket/goods/price-sync', data, inlineBusinessError: true })

export interface SessionPriceDefault {
  templateProductId: number
  label: string
  price: number | null
  source: 'preset' | 'day' | 'mixed'
  options: { time: string; price: number }[]
}
export const getSessionPrices = (channelId: number, goodsId: number, date: string) =>
  request.get<SessionPriceDefault[]>({
    url: '/ticket/goods/session-prices',
    params: { channelId, goodsId, date }
  })
export const addGoodsSession = (data: {
  channelId: number
  goodsId: number
  date: string
  time: string
  cutoffMinutes: number
  basic?: {
    name: string
    coverUrl: string
    description: string
    mapUrl?: string
    seatMapUrl?: string
    salesText?: string
  }
  prices: { templateProductId: number; price: number; stock: number }[]
}) =>
  request.post<{ created: number }>({
    url: '/ticket/goods/session-add',
    data,
    inlineBusinessError: true
  })

export interface Channel {
  id?: number
  name: string
  appid: string
  secretEnv?: string
  payAppKey?: string
  bannerUrl: string
  themeColor: string
  enabled: boolean
}
export interface Product {
  id?: number
  channelId: number
  name: string
  coverUrl: string
  mapUrl?: string
  seatMapUrl?: string
  description: string
  sessionLabel: string
  price: number
  stock: number
  held?: number
  sold?: number
  scheduled?: boolean
  areaName?: string
  unit?: string
  adultCount?: number
  discountCount?: number
  eligibility?: string
  experience?: string
  enabled: boolean
}
export interface Support {
  id?: number
  channelId: number
  name: string
  kind: 'PHONE' | 'NATIVE'
  value: string
  sortOrder: number
  enabled: boolean
}
export interface Schedule {
  id: number
  productId: number
  performanceDate: string
  sessionTime: string
  price: number
  stock: number
  held: number
  sold: number
  available: number
  saleEndAt: string
  enabled: boolean
}
export interface ScheduleBatch {
  channelId: number
  productId: number
  startDate: string
  endDate: string
  times: string[]
  weekdays: number[]
  price: number
  stock: number
  cutoffMinutes: number
  enabled: boolean
  overwrite: boolean
}
export const getSchedules = (channelId: number, productId: number, month: string) =>
  request.get<Schedule[]>({ url: '/ticket/schedule/list', params: { channelId, productId, month } })
export const saveSchedules = (data: ScheduleBatch) =>
  request.post<{ created: number; updated: number; skipped: number }>({
    url: '/ticket/schedule/batch',
    data,
    inlineBusinessError: true
  })
export interface TicketOrder {
  guestMobileFull?: string
  guestNameMasked?: string
  guestMobileMasked?: string
  guestIdMasked?: string

  refundStatus?: string
  refundId?: string
  refundAmount?: number

  id: string
  channelId: number
  productName: string
  sessionLabel: string
  quantity: number
  amount: number
  status: 'WAITING' | 'PAID' | 'CLOSED' | 'REFUNDED'
  pickupType: 'PHONE' | 'ID'
  pickupSuffix: string
  pickedUp: boolean
  createdAt: string | number
  paidAt?: string | number
  channelName?: string
  appid?: string
  simulatedPayment?: boolean
  scheduleId?: number
  performanceDate?: string | number
  sessionTime?: string
  unit?: string
}
export const getPaymentMode = () =>
  request.get<{ simulated: boolean }>({ url: '/ticket/payment-mode' })
export const getChannels = () => request.get<Channel[]>({ url: '/ticket/channel/list' })
export const saveChannel = (data: Channel) =>
  request.post<number>({ url: '/ticket/channel/save', data, inlineBusinessError: true })
export const getProducts = (channelId: number) =>
  request.get<Product[]>({ url: '/ticket/product/list', params: { channelId } })
export const saveProduct = (data: Product) =>
  request.post<number>({ url: '/ticket/product/save', data, inlineBusinessError: true })
export const getSupports = (channelId: number) =>
  request.get<Support[]>({ url: '/ticket/support/list', params: { channelId } })
export const saveSupport = (data: Support) =>
  request.post<number>({ url: '/ticket/support/save', data, inlineBusinessError: true })
export const getOrders = (params: {
  channelId?: number
  orderNo?: string
  productName?: string
  suffix?: string
  pickupType?: string
  page: number
}) => request.get<TicketOrder[]>({ url: '/ticket/order/list', params })
export const pickup = (id: string) =>
  request.post<boolean>({ url: '/ticket/order/pickup', params: { id } })

export const getWechatCredentialStatus = (channelId: number) =>
  request.get<{ configured: boolean; source: string }>({
    url: '/ticket/channel/wechat',
    params: { channelId }
  })
export const saveWechatCredential = (channelId: number, appSecret: string) =>
  request.post({
    url: '/ticket/channel/wechat/save',
    data: { channelId, appSecret },
    inlineBusinessError: true
  })

export interface TicketRefund {
  guestNameMasked?: string
  guestMobileMasked?: string
  guestIdMasked?: string
  id: string
  channelId: number
  channelName: string
  appid: string
  orderId: string
  productName: string
  sessionLabel: string
  paidAmount: number
  amount: number
  fee: number
  reason: string
  status: string
  reviewNote: string
  errorMessage: string
  simulatedPayment: boolean
  createdAt: string
  completedAt?: string
}
export interface RefundOrder extends TicketOrder {
  channelName: string
  appid: string
  canRefund: boolean
  unavailableReason: string
  refundRuleText: string
  refundAmount: number
}
export const getRefundOrder = (orderId: string, channelId?: number) =>
  request.get<RefundOrder>({
    url: '/ticket/refund/order',
    params: { orderId, channelId },
    inlineBusinessError: true
  })
export const manualRefund = (data: {
  orderId: string
  channelId: number
  amount: number
  reason: string
}) => request.post<string>({ url: '/ticket/refund/manual', data, inlineBusinessError: true })
export const getRefunds = (params: {
  channelId?: number
  status?: string
  page: number
  orderId?: string
}) => request.get<TicketRefund[]>({ url: '/ticket/refund/list', params })
export const reviewRefund = (data: { id: string; approve: boolean; note: string }) =>
  request.post({ url: '/ticket/refund/review', data, inlineBusinessError: true })
export const retryRefund = (id: string) =>
  request.post({ url: '/ticket/refund/retry', params: { id }, inlineBusinessError: true })
export const getRefundLogs = (id: string) =>
  request.get<Record<string, any>[]>({ url: '/ticket/refund/logs', params: { id } })

export interface TicketVisitor {
  name: string
  mobile: string
  idCard: string
}

export const revealOrderVisitor = (data: { id: string; purpose: string }) =>
  request.post<TicketVisitor>({
    url: '/ticket/order/visitor',
    data,
    inlineBusinessError: true
  })

export const revealOrderVisitors = (data: { ids: string[]; purpose: string }) =>
  request.post<Record<string, TicketVisitor>>({
    url: '/ticket/order/visitors',
    data,
    inlineBusinessError: true
  })

export interface TicketUser {
  id: number
  channelId: number
  channelName: string
  nickname: string
  mobile: string
  registeredAt: string | number
  orderCount: number
  paidAmount: number
  status: number
}
export type TicketUserOrder = Pick<
  TicketOrder,
  | 'id'
  | 'productName'
  | 'sessionLabel'
  | 'quantity'
  | 'amount'
  | 'status'
  | 'pickedUp'
  | 'createdAt'
  | 'simulatedPayment'
  | 'refundStatus'
  | 'refundAmount'
>
export const getTicketUsers = (params: {
  channelId?: number
  keyword?: string
  page: number
  pageSize: number
}) => request.get<{ list: TicketUser[]; total: number }>({ url: '/ticket/user/list', params })
export const getTicketUserOrders = (channelId: number, userId: number, page: number) =>
  request.get<{ list: TicketUserOrder[]; total: number }>({
    url: '/ticket/user/orders',
    params: { channelId, userId, page }
  })
