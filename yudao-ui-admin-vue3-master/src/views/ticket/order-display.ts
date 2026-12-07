import type { TicketOrder } from '@/api/ticket'

export function ticketDate(value: unknown, withTime = false): string {
  if (value === undefined || value === null || value === '') return '—'
  const text = String(value).trim()
  // SQL local date/time strings already use the business timezone.
  if (/^\d{4}-\d{2}-\d{2}(?:[ T]\d{2}:\d{2}(?::\d{2})?(?:\.\d+)?)?$/.test(text)) {
    return withTime ? text.replace('T', ' ').slice(0, 16) : text.slice(0, 10)
  }
  const date = new Date(
    /^\d{10,13}$/.test(text) ? Number(text) * (text.length === 10 ? 1000 : 1) : text
  )
  if (Number.isNaN(date.getTime())) return '—'
  const parts = new Intl.DateTimeFormat('en-GB', {
    timeZone: 'Asia/Shanghai',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    hourCycle: 'h23'
  }).formatToParts(date)
  const part = (name: string) => parts.find((p) => p.type === name)?.value || ''
  const day = `${part('year')}-${part('month')}-${part('day')}`
  return withTime ? `${day} ${part('hour')}:${part('minute')}` : day
}

export function performanceText(order: TicketOrder): string {
  const date = ticketDate(order.performanceDate)
  return date === '—'
    ? order.sessionLabel || '无指定场次'
    : `${date}${order.sessionTime ? ' ' + order.sessionTime.slice(0, 5) : ''}`
}

export function orderStatus(order: TicketOrder): string {
  if (order.refundStatus === 'SUCCESS' || order.status === 'REFUNDED') return '已退款'
  if (order.refundStatus === 'PROCESSING') return '退款中'
  if (order.refundStatus === 'APPLIED') return '待处理退款'
  if (order.refundStatus === 'FAILED') return '退款失败'
  return { PAID: '已付款', WAITING: '待付款', CLOSED: '已关闭' }[order.status] || '—'
}

export function orderStatusType(order: TicketOrder): 'success' | 'info' | 'warning' | 'danger' {
  if (order.refundStatus === 'FAILED') return 'danger'
  if (['APPLIED', 'PROCESSING'].includes(order.refundStatus || '')) return 'warning'
  return order.status === 'PAID' && order.refundStatus !== 'SUCCESS' ? 'success' : 'info'
}

/** Only a UI affordance. The server rechecks the order when opening and submitting. */
export function canStartRefund(order: TicketOrder): boolean {
  return (
    order.status === 'PAID' &&
    !order.pickedUp &&
    (!order.refundStatus || order.refundStatus === 'NONE') &&
    order.amount > 0
  )
}

export const ticketMoney = (amount: number) => (amount / 100).toFixed(2)
