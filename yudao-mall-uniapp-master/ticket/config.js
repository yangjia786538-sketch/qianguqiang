let defaultApiBaseUrl = 'http://127.0.0.1:48080/app-api';
// #ifdef H5
defaultApiBaseUrl = '/app-api';
// #endif
// API_BASE_URL is the shared server; AppSecret is NEVER packaged in this application.
export const ticketConfig = {
  apiBaseUrl: import.meta.env.VITE_QGQ_API_BASE_URL || defaultApiBaseUrl,
  tenantId: '1',
  // #ifndef MP-WEIXIN
  h5PreviewAppid: import.meta.env.VITE_QGQ_PREVIEW_APPID || '', // H5 catalog preview only; payment still requires WeChat.
  // #endif
};

export function currentAppid() {
  // #ifdef MP-WEIXIN
  return uni.getAccountInfoSync().miniProgram.appId;
  // #endif
  // #ifndef MP-WEIXIN
  if (!ticketConfig.h5PreviewAppid) throw new Error('请先配置预览 AppID');
  return ticketConfig.h5PreviewAppid;
  // #endif
}
