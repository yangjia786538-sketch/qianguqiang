package cn.iocoder.yudao.module.ticket.job;

import cn.iocoder.yudao.framework.tenant.core.util.TenantUtils;
import cn.iocoder.yudao.module.ticket.service.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.*;
import org.springframework.stereotype.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Component
@EnableScheduling
public class TicketPaymentJob {
    private static final Logger LOG=LoggerFactory.getLogger(TicketPaymentJob.class);
    private final TicketStore db;
    private final TicketOrderService orders;
    @org.springframework.beans.factory.annotation.Autowired private TicketRefundService refunds;
    @Value("${qgq.ticket.tenant-id:1}") private long tenant;
    public TicketPaymentJob(TicketStore db,TicketOrderService orders) { this.db=db; this.orders=orders; }
    @Scheduled(fixedDelayString="${qgq.ticket.sync-delay-ms:30000}")
    public void sync() {
        TenantUtils.execute(tenant,() -> {
            refunds.reconcile();
            // Rotate every attempt so one uncertain gateway response cannot starve later orders.
            for(var row:db.list("SELECT id FROM ticket_order WHERE tenant_id=? AND status='WAITING' ORDER BY synced_at,id LIMIT 100",tenant)) {
                String id=TicketStore.string(row,"id");
                try { orders.sync(id,null); }
                catch(Exception e) { LOG.warn("Ticket payment reconciliation failed for order {} ({})",id,e.getClass().getSimpleName()); }
                finally { db.update("UPDATE ticket_order SET synced_at=CURRENT_TIMESTAMP WHERE tenant_id=? AND id=?",tenant,id); }
            }
        });
    }
}
