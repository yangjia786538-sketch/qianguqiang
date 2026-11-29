export const WECHAT_MINI_CHANNEL = 'wx_lite'

export const requireWechatMiniChannel = (code: string) => {
  if (code !== WECHAT_MINI_CHANNEL) throw new Error('本系统仅配置微信小程序支付')
}
