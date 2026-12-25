import request from '@/config/axios'

export interface PaymentProgram {
  id: number
  name: string
  appid: string
  enabled: boolean
  associated: boolean
  merchantId: string
  merchantName: string
  paymentChannelId?: number
  paymentStatus: 'READY' | 'UNCONFIGURED' | 'DISABLED'
  paymentProblem?: string
  orderNotifyUrl?: string
  refundNotifyUrl?: string
}
export interface MerchantProfile {
  revision: number
  merchantName: string
  merchantId: string
  merchantLocked: boolean
  publicBaseUrl: string
  feeRate: number
  apiV3KeyConfigured: boolean
  certificateConfigured: boolean
  privateKeyConfigured: boolean
  publicKeyConfigured: boolean
  publicKeyId: string
  certificateSerial: string
  certificateExpiresAt: string | null
  ready: boolean
  blockers: string[]
}

export interface PaymentSettings extends MerchantProfile {
  merchants: MerchantProfile[]
  simulated: boolean
  canActivate: boolean
  activationBlockers: string[]
  programs: PaymentProgram[]
}
export interface MerchantUpdate {
  profileId?: string
  revision: number
  merchantName: string
  merchantId: string
  publicBaseUrl: string
  feeRate: number
  apiV3Key: string
  merchantCertificate: string
  privateKeyContent: string
  publicKeyId: string
  publicKeyContent: string
  activateRealPayment?: boolean
}
export const getPaymentSettings = () =>
  request.get<PaymentSettings>({ url: '/ticket/payment/settings' })
export const savePaymentMerchant = (data: MerchantUpdate) =>
  request.post<PaymentSettings>({
    url: '/ticket/payment/merchant/save',
    data,
    inlineBusinessError: true
  })
export const connectPaymentProgram = (
  channelId: number,
  revision: number,
  merchantId: string,
  expectedPaymentChannelId: number
) =>
  request.post<PaymentSettings>({
    url: '/ticket/payment/channel/connect',
    data: { channelId, revision, merchantId, expectedPaymentChannelId },
    inlineBusinessError: true
  })
export const checkPaymentSettings = () =>
  request.post<PaymentSettings>({ url: '/ticket/payment/check', inlineBusinessError: true })
