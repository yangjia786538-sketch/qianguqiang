import { ref } from 'vue'
export type TicketSection =
  | 'channels'
  | 'home'
  | 'agreements'
  | 'products'
  | 'calendar'
  | 'reports'
  | 'orders'
  | 'refunds'
  | 'supports'
  | 'users'
  | 'payments'
export const ticketSection = ref<TicketSection>('channels')
export const ticketSections = new Set<string>([
  'channels',
  'home',
  'agreements',
  'products',
  'calendar',
  'reports',
  'orders',
  'refunds',
  'users',
  'supports',
  'payments'
])
let handler: ((section: string) => Promise<void>) | undefined
export function registerTicketNavigation(value: typeof handler) {
  handler = value
}
export async function navigateTicketSection(section: TicketSection) {
  if (handler) await handler(section)
}
