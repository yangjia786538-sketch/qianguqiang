package cn.iocoder.yudao.module.pay.service.channel;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.module.pay.controller.admin.channel.vo.PayChannelCreateReqVO;
import cn.iocoder.yudao.module.pay.controller.admin.channel.vo.PayChannelUpdateReqVO;
import cn.iocoder.yudao.module.pay.dal.dataobject.channel.PayChannelDO;
import cn.iocoder.yudao.module.pay.dal.mysql.channel.PayChannelMapper;
import cn.iocoder.yudao.module.pay.enums.PayChannelEnum;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class WechatOnlyChannelTest {
    private PayChannelServiceImpl service;
    private PayChannelMapper mapper;

    @BeforeEach
    void setUp() {
        service = new PayChannelServiceImpl();
        mapper = mock(PayChannelMapper.class);
        ReflectionTestUtils.setField(service, "payChannelMapper", mapper);
        ReflectionTestUtils.setField(service, "wechatOnly", true);
    }

    private PayChannelDO channel(long id, String code) {
        return new PayChannelDO().setId(id).setAppId(9L).setCode(code).setStatus(0);
    }

    @Test
    void nonWechatCreationAndSubmissionAreRejectedBeforeDatabaseLookup() {
        for (String code : List.of("alipay_pc", "alipay_lite", "wallet", "mock", "wx_unknown")) {
            var request = new PayChannelCreateReqVO();
            request.setCode(code);
            assertThrows(ServiceException.class, () -> service.createChannel(request), code);
            assertThrows(ServiceException.class, () -> service.validPayChannel(9L, code), code);
        }
        verifyNoInteractions(mapper);
    }

    @Test
    void everyRecognizedWechatChannelRemainsSelectable() {
        for (var type : PayChannelEnum.values()) {
            if (!PayChannelEnum.isWeixin(type.getCode())) continue;
            var row = channel(1L, type.getCode());
            when(mapper.selectByAppIdAndCode(9L, type.getCode())).thenReturn(row);
            assertSame(row, service.validPayChannel(9L, type.getCode()));
        }
    }

    @Test
    void advertisedChannelsContainOnlyRecognizedWechatTypes() {
        when(mapper.selectListByAppId(9L, 0)).thenReturn(List.of(
                channel(1L, "wx_lite"), channel(2L, "mock"), channel(3L, "wallet"),
                channel(4L, "alipay_pc"), channel(5L, "wx_unknown")));
        assertEquals(List.of("wx_lite"), service.getEnableChannelList(9L).stream().map(PayChannelDO::getCode).toList());
    }

    @Test
    void oldNonWechatChannelCannotBeReenabledByItsId() {
        when(mapper.selectById(2L)).thenReturn(channel(2L, "mock"));
        var request = new PayChannelUpdateReqVO();
        request.setId(2L);
        request.setStatus(0);
        assertThrows(ServiceException.class, () -> service.updateChannel(request));
        verify(mapper, never()).updateById(any(PayChannelDO.class));
    }

    @Test
    void legacyChannelCanBeDisabledWithoutChangingCredentials() {
        when(mapper.selectById(2L)).thenReturn(channel(2L, "mock"));
        var request = new PayChannelUpdateReqVO();
        request.setId(2L);
        request.setStatus(1);
        service.updateChannel(request);
        var captured = org.mockito.ArgumentCaptor.forClass(PayChannelDO.class);
        verify(mapper).updateById(captured.capture());
        assertEquals(1, captured.getValue().getStatus());
        assertNull(captured.getValue().getConfig());
    }

    @Test
    void historicCallbackLookupIsPreservedAndGenericProfileKeepsItsBehavior() {
        var old = channel(2L, "mock");
        when(mapper.selectById(2L)).thenReturn(old);
        assertSame(old, service.validPayChannel(2L));
        ReflectionTestUtils.setField(service, "wechatOnly", false);
        when(mapper.selectByAppIdAndCode(9L, "mock")).thenReturn(old);
        assertSame(old, service.validPayChannel(9L, "mock"));
    }
}
