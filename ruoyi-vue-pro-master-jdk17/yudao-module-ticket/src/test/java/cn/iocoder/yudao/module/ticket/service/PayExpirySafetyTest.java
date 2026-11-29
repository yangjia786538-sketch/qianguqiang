package cn.iocoder.yudao.module.ticket.service;

import cn.iocoder.yudao.module.pay.service.order.PayOrderServiceImpl;
import cn.iocoder.yudao.module.pay.dal.mysql.order.PayOrderMapper;
import cn.iocoder.yudao.module.pay.dal.dataobject.order.PayOrderDO;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PayExpirySafetyTest {
    @Test void expiryDelegatesToTheGatewayClosePathAndDoesNotLocallyCloseWaitingPayments() {
        var mapper=mock(PayOrderMapper.class);
        var order=new PayOrderDO().setId(9L).setStatus(0);
        when(mapper.selectListByStatusAndExpireTimeLt(eq(0),any())).thenReturn(List.of(order));
        when(mapper.selectById(9L)).thenReturn(order);
        var service=spy(new PayOrderServiceImpl());
        ReflectionTestUtils.setField(service,"orderMapper",mapper);
        doNothing().when(service).closeOrder(9L); // A gateway timeout leaves the local payment WAITING.
        assertEquals(0,service.expireOrder());
        verify(service).closeOrder(9L);
        verify(mapper,never()).updateByIdAndStatus(anyLong(),anyInt(),any());
    }
    @Test void expiryCountsOnlyConfirmedClosedPayments() {
        var mapper=mock(PayOrderMapper.class);
        var order=new PayOrderDO().setId(9L).setStatus(0);
        when(mapper.selectListByStatusAndExpireTimeLt(eq(0),any())).thenReturn(List.of(order));
        when(mapper.selectById(9L)).thenReturn(order);
        var service=spy(new PayOrderServiceImpl());
        ReflectionTestUtils.setField(service,"orderMapper",mapper);
        doAnswer(call -> { order.setStatus(30); return null; }).when(service).closeOrder(9L);
        assertEquals(1,service.expireOrder());
    }
}
