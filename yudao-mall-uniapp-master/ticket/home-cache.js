import { ticketConfig, currentAppid } from './config';

const lifetime = 7 * 24 * 60 * 60 * 1000;
const cacheKey = () => `qgq_home_v1_${ticketConfig.apiBaseUrl}_${ticketConfig.tenantId}_${currentAppid()}`;
const fields = ['bannerUrl', 'title', 'subtitle', 'showTitle', 'showSubtitle', 'imagePosition', 'motion', 'buttonText', 'targetProductId'];

// Only public homepage artwork/settings are stored; ticket prices and stock always come from the API.
export function readHomeCache() {
  try {
    const cached = uni.getStorageSync(cacheKey());
    if (!cached || !cached.home || !Number.isFinite(cached.savedAt) || Date.now() - cached.savedAt > lifetime) return null;
    return cached.home;
  } catch { return null; }
}

export function saveHomeCache(home) {
  try {
    const value = {};
    for (const field of fields) if (home[field] !== undefined) value[field] = home[field];
    uni.setStorageSync(cacheKey(), { savedAt: Date.now(), home: value });
  } catch { /* The homepage still works when storage is full or unavailable. */ }
}
