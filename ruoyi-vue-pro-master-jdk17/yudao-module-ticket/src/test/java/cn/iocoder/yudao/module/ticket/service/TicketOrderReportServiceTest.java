package cn.iocoder.yudao.module.ticket.service;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class TicketOrderReportServiceTest {
    static class Store extends TicketStore {
        String countSql,listSql;Object[] bound;long count=21;
        Store(){super(null);}
        @Override public long tenant(){return 7;}
        @Override public Map<String,Object> one(String sql,Object...args){countSql=sql;return Map.of("total",count);}
        @Override public List<Map<String,Object>> list(String sql,Object...args){listSql=sql;bound=args;return List.of();}
    }
    @Test void filtersAreBoundAndDatesIncludeWholeEndDay(){
        var db=new Store();var service=new TicketOrderReportService(db);
        var result=service.query(3L,"2026-12-01","2026-12-07","%' OR 1=1","PAID",2,false);
        assertEquals(21L,result.get("total"));
        assertTrue(db.countSql.contains("tenant_id=?"));assertTrue(db.countSql.contains("status='PAID' AND refund_status<>'SUCCESS'"));
        assertFalse(db.listSql.contains("OR 1=1"));assertEquals(7L,db.bound[0]);assertEquals(3L,db.bound[1]);
        assertEquals("2026-12-08T00:00",db.bound[3].toString());assertEquals("%' OR 1=1",db.bound[4]);
        assertEquals(20,db.bound[5]);assertEquals(20,db.bound[6]);
    }
    @Test void exportUsesSameRefundFilterAndAllMatchesInsteadOfCurrentPage(){
        var db=new Store();var service=new TicketOrderReportService(db);
        service.query(null,null,null,null,"REFUNDED",3,true);
        assertTrue(db.listSql.contains("refund_status='SUCCESS'"));assertEquals(50000,db.bound[1]);assertEquals(0,db.bound[2]);
        db.count=50001;assertThrows(RuntimeException.class,()->service.query(null,null,null,null,"ALL",1,true));
    }
    @Test void rejectsInvalidFilters(){
        var service=new TicketOrderReportService(new Store());
        assertThrows(RuntimeException.class,()->service.query(null,"bad",null,null,"ALL",1,false));
        assertThrows(RuntimeException.class,()->service.query(null,"2026-12-07","2026-12-01",null,"ALL",1,false));
        assertThrows(RuntimeException.class,()->service.query(null,null,null,null,"bad",1,false));
    }
}
