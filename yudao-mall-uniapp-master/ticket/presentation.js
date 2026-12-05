export const orderTabs = [
  { key: 'ALL', label: '全部' },
  { key: 'WAITING', label: '待付款', icon: 'wallet', count: 'waiting' },
  { key: 'PAID', label: '已付款', icon: 'ticket', count: 'paid' },
  { key: 'COMPLETED', label: '已完成', icon: 'check', count: 'completed' },
  { key: 'REFUND', label: '退款/售后', icon: 'document', count: 'refunds' },
  { key: 'CLOSED', label: '已关闭', icon: 'close', count: 'closed' },
];
export const canBuy = p => p.scheduled ? p.fromPrice != null : Number(p.available) > 0;
export const startingPrice = p => p.scheduled ? p.fromPrice : p.price;
// Generated ticket names end in a time and variant. Keep the stored snapshot
// intact, while showing the performance time only once on the detail page.
function orderTicketParts(order) {
  const name = order.productName || '';
  const match = name.match(/^(.*) · ((?:[01]\d|2[0-3]):[0-5]\d)(?:\s*\/\s*(.+))?$/);
  if (!match || !String(order.sessionLabel || '').includes(match[2])) return [name, ''];
  return [match[1], match[3] || ''];
}
export const orderTicketTitle = order => orderTicketParts(order)[0];
export const orderTicketSpecification = order => orderTicketParts(order)[1];
export function openTickets() { uni.switchTab({ url: '/pages/ticket/tickets' }); }
export function openSupport() { uni.switchTab({ url: '/pages/ticket/support' }); }
export function openOrders(state = 'ALL') { uni.navigateTo({ url: `/pages/ticket/orders?state=${encodeURIComponent(({ READY: 'PAID', PICKED: 'COMPLETED' })[state] || state)}` }); }
export function openGuide(section = 'booking') { uni.navigateTo({ url: `/pages/ticket/guide?section=${encodeURIComponent(section)}` }); }
export function openLogin(state = '') {
  const query = orderTabs.some(tab => tab.key === state) ? `?state=${encodeURIComponent(({ READY: 'PAID', PICKED: 'COMPLETED' })[state] || state)}` : '';
  uni.navigateTo({ url: '/pages/ticket/login' + query });
}
