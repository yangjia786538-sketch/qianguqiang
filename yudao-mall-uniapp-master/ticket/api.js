import { ticketConfig, currentAppid } from './config';
const tokenKey = (appid = currentAppid()) => `qgq_token_v2_${ticketConfig.apiBaseUrl.replace(/\/$/, '')}_${ticketConfig.tenantId}_${appid}`;
export function hasLogin() { try { return Boolean(uni.getStorageSync(tokenKey())); } catch { return false; } }
export function logout() { uni.removeStorageSync(tokenKey()); }

// Only public catalogue reads can be replayed. Order reads may synchronise payments.
const retryablePaths = new Set(['/catalog', '/calendar', '/calendars']);
const failureType = message => {
  if (/not in domain|domain list|合法域名/i.test(message)) return 'domain';
  if (/ssl|tls|certificate/i.test(message)) return 'tls';
  if (/timeout|timed out/i.test(message)) return 'timeout';
  if (/abort|cancel/i.test(message)) return 'abort';
  if (/dns|resolve host/i.test(message)) return 'dns';
  return 'network';
};

function reportRead(path, kind, attempt, elapsed) {
  // No URLs, response bodies, credentials or raw error text in diagnostic events.
  try {
    if (typeof wx !== 'undefined') {
      wx.getRealtimeLogManager?.().warn('ticket-read', path, kind, attempt, elapsed);
    }
  } catch { /* Diagnostics must not block the request. */ }
}

export function request(path, { method = 'GET', data, auth = false, token, scope } = {}) {
  const appTokenKey = tokenKey();
  const safeRead = method === 'GET' && !auth && retryablePaths.has(path);
  const header = { 'tenant-id': ticketConfig.tenantId, 'Content-Type': 'application/json' };
  if (auth) header.Authorization = 'Bearer ' + (token || uni.getStorageSync(appTokenKey) || '');
  return new Promise((resolve, reject) => {
    let task, timer, finished = false, attempt = 0;
    const finish = (handler, value) => {
      if (finished) return;
      finished = true;
      scope?.pending.delete(cancel);
      handler(value);
    };
    function cancel() {
      if (finished) return;
      if (timer != null) clearTimeout(timer);
      finish(reject, new Error('已取消加载'));
      try { task?.abort?.(); } catch { /* Platform already released it. */ }
    }
    if (scope?.cancelled) return cancel();
    scope?.pending.add(cancel);
    function send() {
      if (finished) return;
      const started = Date.now();
      attempt++;
      const failure = (kind, message) => {
        if (finished) return;
        if (safeRead) reportRead(path, kind, attempt, Date.now() - started);
        if (safeRead && attempt < 3 && !['domain', 'tls', 'abort'].includes(kind)) {
          timer = setTimeout(send, attempt === 1 ? 300 : 750);
          return;
        }
        const error = new Error(message);
        error.kind = kind;
        finish(reject, error);
      };
      try {
        task = uni.request({
          url: ticketConfig.apiBaseUrl.replace(/\/$/, '') + '/ticket' + path,
          method, data, header, timeout: safeRead ? 5000 : 15000,
          success(res) {
            if (finished) return;
            const body = res.data;
            if (res.statusCode === 401 || body?.code === 401) {
              if (auth && !token) uni.removeStorageSync(appTokenKey);
              return finish(reject, new Error('登录已过期，请重新操作'));
            }
            if (safeRead && [502, 503, 504].includes(res.statusCode)) {
              return failure('http-' + res.statusCode, '服务暂时繁忙，请稍后重试');
            }
            if (res.statusCode !== 200 || !body || body.code !== 0) {
              return finish(reject, new Error(body?.msg || '请求失败，请稍后重试'));
            }
            finish(resolve, body.data);
          },
          fail(err) {
            const kind = failureType(err?.errMsg || '');
            const hints = { timeout: '网络连接超时，请重试', domain: '服务域名未配置，请联系客服', tls: '安全连接失败，请稍后重试' };
            failure(kind, hints[kind] || '网络连接失败，请检查网络后重试');
          },
        });
      } catch (e) { finish(reject, e); }
    }
    send();
  });
}
export const loadProfile = () => request('/profile', { auth: true, data: { appid: currentAppid() } });
export async function loadAgreement() {
  const appid = currentAppid();
  const result = await request('/agreement', { data: { appid } });
  if (appid !== currentAppid() || !Number.isSafeInteger(result?.version) || result.version < 0 ||
      !result.content?.terms?.trim() || !result.content?.privacy?.trim()) {
    throw new Error('协议读取失败，请重试');
  }
  return result;
}

export async function bindWechatPhone(code, agreementVersion) {
  if (!code || typeof code !== 'string') throw new Error('请先授权手机号');
  // #ifndef MP-WEIXIN
  throw new Error('请在小程序内登录购票');
  // #endif
  // #ifdef MP-WEIXIN
  const appid = currentAppid();
  if (!Number.isSafeInteger(agreementVersion) || agreementVersion < 0) throw new Error('请先阅读并同意协议');
  const consent = { agreementVersion, accepted: true };
  const loginCode = await new Promise((resolve, reject) => uni.login({
    provider: 'weixin', success: r => resolve(r.code), fail: () => reject(new Error('登录失败，请稍后重试')),
  }));
  const session = await request('/login', { method: 'POST', data: { appid, code: loginCode, ...consent } });
  if (!session?.accessToken || (session.appid && session.appid !== appid)) throw new Error('登录信息无效，请重试');
  if (appid !== currentAppid()) throw new Error('小程序已切换，请重新授权');
  // Only the binding request may use the provisional session.
  const profile = await request('/phone/bind', { method: 'POST', auth: true, token: session.accessToken, data: { appid, code, ...consent } });
  if (!profile?.phoneBound || appid !== currentAppid()) throw new Error('登录未完成，请重新授权。');
  uni.setStorageSync(tokenKey(appid), session.accessToken);
  return profile;
  // #endif
}
// Keep only the latest public list in memory. Checkout and selection always read live data.
let lastList;
export function recentCatalog() {
  if (lastList?.key !== tokenKey() || Date.now() - lastList.time > 5 * 60 * 1000) return null;
  return lastList.data;
}
export async function loadCatalog(scope) {
  const appid = currentAppid();
  const key = tokenKey(appid);
  try {
    const data = await request('/catalog', { data: { appid }, scope });
    if (!scope?.cancelled && key === tokenKey() && data?.channel?.appid === appid && Array.isArray(data.products)) {
      lastList = { key, time: Date.now(), data: {
        products: data.products, simulatedPayment: data.simulatedPayment,
        bannerUrl: data.home?.bannerUrl || data.channel.bannerUrl || '',
      }};
    }
    return data;
  } catch (e) {
    if (!scope?.cancelled && !e.kind && lastList?.key === key) lastList = undefined;
    throw e;
  }
}
export const loadCalendar = (productId, month, scope) => request('/calendar', { data: { appid: currentAppid(), productId, month }, scope });
export const loadCalendars = (ids, month, scope) => request('/calendars', {
  data: { appid: currentAppid(), productIds: ids.join(','), month }, scope,
});
export const createOrder = data => request('/order/create', { method: 'POST', auth: true, data: { ...data, appid: currentAppid() } });
export const loadOrders = (page, state = 'ALL', query = '') => request('/order/list', { auth: true, data: { appid: currentAppid(), page, state, query } });
export const loadOrderSummary = () => request('/order/summary', { auth: true, data: { appid: currentAppid() } });
export const loadOrder = (id, sync = false) => request('/order/get', { auth: true, data: { appid: currentAppid(), id, sync } });
export const submitOrder = id => request(`/order/pay?appid=${encodeURIComponent(currentAppid())}&id=${encodeURIComponent(id)}`, { method: 'POST', auth: true });
export const money = fen => (Number(fen || 0) / 100).toFixed(2);
export const refundLabels = { APPLIED: '客服处理中', PROCESSING: '退款处理中', SUCCESS: '已退款', REJECTED: '退款未通过，请联系客服', FAILED: '退款异常，客服处理中' };
export const loadRefund = orderId => request('/refund/get', { auth: true, data: { appid: currentAppid(), orderId } });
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
