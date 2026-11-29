import { ref } from 'vue'
export type TicketSection =
  'channels' | 'home' | 'products' | 'calendar' | 'orders' | 'refunds' | 'supports' | 'users'
export const ticketSection = ref<TicketSection>('channels')
export const ticketSections = new Set<string>([
  'channels',
  'home',
  'products',
  'calendar',
  'orders',
  'refunds',
  'users',
  'supports'
])
let handler: ((section: string) => Promise<void>) | undefined
export function registerTicketNavigation(value: typeof handler) {
  handler = value
}
export async function navigateTicketSection(section: TicketSection) {
  if (handler) await handler(section)
}
