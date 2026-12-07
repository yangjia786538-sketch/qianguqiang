import { ticketConfig, currentAppid } from './config';
const loginTasks = new Map();
const tokenKey = (appid = currentAppid()) => `qgq_token_v2_${ticketConfig.apiBaseUrl.replace(/\/$/, '')}_${ticketConfig.tenantId}_${appid}`;
export function hasLogin() { try { return Boolean(uni.getStorageSync(tokenKey())); } catch { return false; } }
export function logout() { uni.removeStorageSync(tokenKey()); }

export function request(path, { method = 'GET', data, auth = false } = {}) {
  const appTokenKey = tokenKey();
  return new Promise((resolve, reject) => {
    const header = { 'tenant-id': ticketConfig.tenantId, 'Content-Type': 'application/json' };
    if (auth) header.Authorization = `Bearer ${uni.getStorageSync(appTokenKey) || ''}`;
    uni.request({
      url: ticketConfig.apiBaseUrl.replace(/\/$/, '') + '/ticket' + path,
      method, data, header, timeout: 15000,
      success(res) {
        const body = res.data;
        if (res.statusCode === 401 || body?.code === 401) {
          uni.removeStorageSync(appTokenKey);
          reject(new Error('登录已过期，请重新操作')); return;
        }
        if (res.statusCode !== 200 || !body || body.code !== 0) {
          reject(new Error(body?.msg || '请求失败，请稍后重试')); return;
        }
        resolve(body.data);
      },
      fail: () => reject(new Error('网络连接失败，请检查网络后重试')),
    });
  });
}
export async function ensureLogin() {
  const appid = currentAppid();
  const appTokenKey = tokenKey(appid);
  if (uni.getStorageSync(appTokenKey)) return;
  if (!loginTasks.has(appTokenKey)) loginTasks.set(appTokenKey, (async () => {
    // #ifndef MP-WEIXIN
    throw new Error('请在微信小程序中登录购票');
    // #endif
    // #ifdef MP-WEIXIN
    const code = await new Promise((resolve, reject) => uni.login({ provider: 'weixin', success: r => resolve(r.code), fail: () => reject(new Error('微信登录失败')) }));
    const result = await request('/login', { method: 'POST', data: { appid, code } });
    if (!result.accessToken || (result.appid && result.appid !== appid)) throw new Error('登录信息无效，请重试');
    uni.setStorageSync(appTokenKey, result.accessToken);
    // #endif
  })().finally(() => { loginTasks.delete(appTokenKey); }));
  await loginTasks.get(appTokenKey);
}
export const loadProfile = () => request('/profile', { auth: true, data: { appid: currentAppid() } });
export async function bindWechatPhone(code) {
  if (!code || typeof code !== 'string') throw new Error('请先授权手机号');
  const appid = currentAppid();
  await ensureLogin();
  if (appid !== currentAppid()) throw new Error('小程序已切换，请重新授权');
  return request('/phone/bind', { method: 'POST', auth: true, data: { appid, code } });
}
export const loadCatalog = () => request('/catalog', { data: { appid: currentAppid() } });
export const loadCalendar = (productId, month) => request('/calendar', { data: { appid: currentAppid(), productId, month } });
export const createOrder = data => request('/order/create', { method: 'POST', auth: true, data: { ...data, appid: currentAppid() } });
export const loadOrders = (page, state = 'ALL', query = '') => request('/order/list', { auth: true, data: { appid: currentAppid(), page, state, query } });
export const loadOrderSummary = () => request('/order/summary', { auth: true, data: { appid: currentAppid() } });
export const loadOrder = (id, sync = false) => request('/order/get', { auth: true, data: { appid: currentAppid(), id, sync } });
export const submitOrder = id => request(`/order/pay?appid=${encodeURIComponent(currentAppid())}&id=${encodeURIComponent(id)}`, { method: 'POST', auth: true });
export const money = fen => (Number(fen || 0) / 100).toFixed(2);
export const refundLabels = { APPLIED: '退款待审核', PROCESSING: '退款处理中', SUCCESS: '已退款', REJECTED: '退款申请已拒绝', FAILED: '退款异常，客服处理中' };
export const loadRefund = orderId => request('/refund/get', { auth: true, data: { appid: currentAppid(), orderId } });
export const applyRefund = (orderId, reason) => request('/refund/apply', { method: 'POST', auth: true, data: { appid: currentAppid(), orderId, reason } });
export const statusText = order => (order.refundStatus !== 'REJECTED' && refundLabels[order.refundStatus]) || (order.status === 'REFUNDED' ? '已退款' : order.status === 'PAID' ? (order.displayState === 'COMPLETED' ? '已完成' : '已付款') : ({ WAITING: '待付款', CLOSED: '已关闭' }[order.status] || order.status));
export const canShowPickup = order => order.status === 'PAID' && order.displayState !== 'COMPLETED' && !order.pickedUp && ['NONE','REJECTED'].includes(order.refundStatus || 'NONE');
export const orderActionText = order => order.status === 'WAITING' ? '继续付款' : order.refundStatus && order.refundStatus !== 'NONE' ? '查看退款' : canShowPickup(order) ? '查看取票信息' : '查看详情';
export const showError = error => uni.showToast({ title: error.message || '操作失败', icon: 'none', duration: 3000 });
export async function confirmPayment(id) {
  let latest = null;
  uni.showLoading({ title: '正在确认支付结果', mask: true });
  try {
    for (let attempt = 0; attempt < 4; attempt++) {
      if (attempt) await new Promise(resolve => setTimeout(resolve, 800));
      try { latest = await loadOrder(id, true); }
      catch { continue; }
      if (latest.status !== 'WAITING') return { order: latest, pending: false };
    }
    return { order: latest, pending: true };
  } finally { uni.hideLoading(); }
}
export async function payOrder(id) {
  const order = await loadOrder(id, true);
  if (order.status === 'PAID') return { order, pending: false };
  if (order.status !== 'WAITING') throw new Error('订单状态已变更，请刷新订单');
  if (order.simulatedPayment) {
    const confirmed = await new Promise((resolve, reject) => uni.showModal({
      title: '模拟支付，不会扣款',
      content: `测试订单金额 ¥${money(order.amount)}。确认后仅模拟付款，用于测试订单和取票流程。`,
      confirmText: '模拟支付', success: result => resolve(result.confirm),
      fail: error => { console.error('模拟支付弹窗失败', error); reject(new Error(error.errMsg || '无法确认模拟支付，请重试')); },
    }));
    if (!confirmed) throw new Error('已取消模拟支付，可在我的订单中继续付款');
  }
  try {
    const result = await submitOrder(id);
    if (!result.simulated && result.status !== 10) {
      if (!result.displayContent) throw new Error('未获取到微信支付参数');
      const params = JSON.parse(result.displayContent);
      await new Promise((resolve, reject) => uni.requestPayment({
        provider: 'wxpay', timeStamp: String(params.timeStamp), nonceStr: params.nonceStr,
        package: params.packageValue || params.package, signType: params.signType, paySign: params.paySign,
        success: resolve,
        fail: result => {
          const error = new Error(result.errMsg?.includes('cancel') ? '已取消支付，可在我的订单中继续付款' : '支付结果暂未确认');
          error.cancelled = Boolean(result.errMsg?.includes('cancel')); reject(error);
        },
      }));
    }
  } catch (error) {
    if (error.cancelled) throw error;
    // A transport error can occur after the server or WeChat accepted payment.
    // Query the business order rather than inviting another payment attempt.
    return confirmPayment(id);
  }
  return confirmPayment(id);
}
