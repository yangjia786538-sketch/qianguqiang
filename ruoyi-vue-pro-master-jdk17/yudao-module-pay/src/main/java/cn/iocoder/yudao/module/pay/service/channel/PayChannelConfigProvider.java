package cn.iocoder.yudao.module.pay.service.channel;

import cn.iocoder.yudao.module.pay.dal.dataobject.channel.PayChannelDO;
import cn.iocoder.yudao.module.pay.framework.pay.core.client.PayClientConfig;

/** Resolve managed credentials only inside the payment gateway, never in admin responses. */
public interface PayChannelConfigProvider {
    boolean supports(PayChannelDO channel);
    PayClientConfig resolve(PayChannelDO channel);
}
