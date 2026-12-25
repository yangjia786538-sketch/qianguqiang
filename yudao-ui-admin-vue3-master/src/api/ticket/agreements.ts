import request from '@/config/axios'

export type DocumentKey = 'terms' | 'privacy'
export interface AgreementContent {
  operator: string
  phone: string
  email: string
  terms: string
  privacy: string
}
export interface AgreementVersion {
  version: number
  content: AgreementContent
  effectiveDate: string
  publishedAt: string
}
export interface AgreementState {
  draft: AgreementContent
  revision: number
  updatedAt: string
  effectiveDate: string
  active: AgreementVersion
  today: string
  history: {
    versionNo: number
    publishedAt: string
    effectiveDate: string
    publishedBy: number
    cancelled: boolean
  }[]
}
export interface Consent {
  identityId: number
  versionNo: number
  acceptedAt: string
}
const base = '/ticket/agreement/'
export const getAgreements = (channelId: number) =>
  request.get<AgreementState>({ url: base + 'get', params: { channelId } })
export const getAgreementVersion = (channelId: number, version: number) =>
  request.get<AgreementVersion>({ url: base + 'version', params: { channelId, version } })
export const getConsents = (channelId: number, page: number) =>
  request.get<Consent[]>({ url: base + 'consents', params: { channelId, page } })
export const writeAgreements = (
  publish: boolean,
  data: { channelId: number; revision: number; content: AgreementContent; effectiveDate: string }
) =>
  request.post<AgreementState>({
    url: base + (publish ? 'publish' : 'save'),
    data,
    inlineBusinessError: true
  })
