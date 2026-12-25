import { money } from './api';

const DRAFT_KEY = 'qgq_booking_draft_v1';
const SEAT_PREFIX_RE = /^(至尊席|尊宾席|贵宾席|豪华席|VIP席|特等席|一等席|二等席|普通席|观众席|豪华沙发席|沙发席)(.*)$/i;
const GOLD_SEAT_RE = /至尊|豪华|VIP|特等/i;

export function baseProductTitle(product) {
  if (!product) return '';
  return product.goodsName || String(product.name || '').split(' · ')[0];
}

export function ticketKind(product) {
  if (!product) return '';
  return (product.sessionLabel || '')
    .split(' / ')
    .filter(part => !/^\d{1,2}:\d{2}$/.test(part) && part !== product.areaName)
    .join(' · ');
}

export function ticketName(product) {
  if (!product) return '通用区域';
  return product.areaName || ticketKind(product) || '通用区域';
}

export function parseTicketMeta(product) {
  const raw = ticketName(product);
  const match = raw.match(SEAT_PREFIX_RE);
  if (match) {
    const seat = match[1];
    let title = match[2].replace(/^[\s·•/\-]+/, '').trim();
    if (!title) {
      title = ticketKind(product) || '标准票';
    } else {
      title = title.replace(/^(亲子套票|家庭套票|双人套票|套票)(\d大\d小.*)$/, '$1 · $2');
    }
    return { seat, title, raw, isGold: GOLD_SEAT_RE.test(seat) };
  }
  return { seat: '', title: raw, raw, isGold: false };
}

export function ticketEligibility(product, showKind = false) {
  if (!product) return '';
  if (product.unit === '套' && (Number(product.adultCount) > 0 || Number(product.discountCount) > 0)) {
    const parts = [];
    if (Number(product.adultCount) > 0) parts.push(`${product.adultCount} 位成人`);
    if (Number(product.discountCount) > 0) parts.push(`${product.discountCount} 位优待游客`);
    if (parts.length) return `每套含 ${parts.join('、')}`;
  }
  if (product.eligibility) return product.eligibility;
  if (showKind) {
    const kind = ticketKind(product);
    const meta = parseTicketMeta(product);
    if (kind && kind !== meta.title && kind !== meta.raw) return kind;
  }
  return '';
}

export function displayPrice(fen) {
  const formatted = money(fen);
  return formatted.endsWith('.00') ? formatted.slice(0, -3) : formatted;
}

export function formatWeekday(date, today) {
  if (!date) return '';
  if (date === today) return '今天';
  const d = new Date(date + 'T12:00:00');
  return ['周日', '周一', '周二', '周三', '周四', '周五', '周六'][d.getDay()] || '';
}

export function buildNoticeData(product) {
  const description = String(product?.description ?? '').replace(/\r\n?/g, '\n');
  const rules = [
    {
      num: '01',
      title: '实名信息',
      body: '一个身份证支持购买多张门票，每单仅需填写 1 位取票人实名信息用于登记与核验。',
    },
    {
      num: '02',
      title: '入园取票',
      body: '付款成功后按票档说明入园，如需现场取纸质票，凭取票人手机号或身份证后 6 位即可查询领取。',
    },
    {
      num: '03',
      title: '退款说明',
      body: '如需退款，请联系客服',
    },
  ];
  return {
    subtitle: product ? `${baseProductTitle(product)} · ${ticketName(product)}` : '',
    description: description.trim() ? description : '',
    rules,
  };
}

export function buildNoticeItems(product) {
  const data = buildNoticeData(product);
  const items = data.rules.map(rule => ({
    title: `${Number(rule.num)}. ${rule.title}`,
    body: rule.body,
  }));
  if (data.description) {
    items.push({ title: '4. 门票与优待说明', body: data.description });
  }
  return items;
}

export function saveBookingDraft(draft) {
  try {
    uni.setStorageSync(DRAFT_KEY, { ...draft, savedAt: Date.now() });
  } catch {
    // Ignore storage quota errors; confirm page also restores via route params.
  }
}

export function readBookingDraft() {
  try {
    const draft = uni.getStorageSync(DRAFT_KEY);
    if (!draft || typeof draft !== 'object') return null;
    if (draft.savedAt && Date.now() - draft.savedAt > 30 * 60 * 1000) return null;
    return draft;
  } catch {
    return null;
  }
}

export function clearBookingDraft() {
  try {
    uni.removeStorageSync(DRAFT_KEY);
  } catch {
    // Ignore storage cleanup errors.
  }
}
