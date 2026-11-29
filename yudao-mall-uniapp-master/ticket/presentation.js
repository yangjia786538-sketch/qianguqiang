export const orderTabs = [
  { key: 'ALL', label: '全部' },
  { key: 'WAITING', label: '待付款', icon: 'wallet', count: 'waiting' },
  { key: 'READY', label: '待取票', icon: 'ticket', count: 'ready' },
  { key: 'PICKED', label: '已取票', icon: 'check', count: 'picked' },
  { key: 'REFUND', label: '退款/售后', icon: 'document', count: 'refunds' },
  { key: 'CLOSED', label: '已关闭', icon: 'close', count: 'closed' },
];
export const canBuy = p => p.scheduled ? p.fromPrice != null : Number(p.available) > 0;
export const startingPrice = p => p.scheduled ? p.fromPrice : p.price;
export function openTickets() { uni.switchTab({ url: '/pages/ticket/tickets' }); }
export function openSupport() { uni.switchTab({ url: '/pages/ticket/support' }); }
export function openOrders(state = 'ALL') { uni.navigateTo({ url: `/pages/ticket/orders?state=${encodeURIComponent(state)}` }); }
export function openGuide(section = 'booking') { uni.navigateTo({ url: `/pages/ticket/guide?section=${encodeURIComponent(section)}` }); }
export function openLogin(state = '') {
  const query = orderTabs.some(tab => tab.key === state) ? `?state=${encodeURIComponent(state)}` : '';
  uni.navigateTo({ url: '/pages/ticket/login' + query });
}
