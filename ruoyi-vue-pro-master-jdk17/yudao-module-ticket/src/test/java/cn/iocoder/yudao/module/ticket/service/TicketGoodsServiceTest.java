package cn.iocoder.yudao.module.ticket.service;

import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static cn.iocoder.yudao.module.ticket.service.TicketStore.*;

class TicketGoodsServiceTest {
    TicketStore db; TicketGoodsService service; TicketCatalogService catalog; TransactionTemplate tx;
    @BeforeEach void setup() {
        TenantContextHolder.setTenantId(1L);
        var source=new JdbcDataSource();
        source.setURL("jdbc:h2:mem:"+UUID.randomUUID()+";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
        new ResourceDatabasePopulator(new ClassPathResource("qgq-ticket.sql")).execute(source);
        db=new TicketStore(new JdbcTemplate(source)); ReflectionTestUtils.setField(db,"platformTenant",1L);
        catalog=new TicketCatalogService(db,mock(TicketPaymentBinding.class));
        service=new TicketGoodsService(db,catalog,new TicketScheduleService(db),new ObjectMapper());
        tx=new TransactionTemplate(new DataSourceTransactionManager(source));
        db.update("INSERT INTO ticket_channel(id,tenant_id,name,appid,secret_env,pay_app_key,enabled) VALUES(1,1,'A','wx1111111111111111','QGQ_WX_SECRET_A','app',true),(2,1,'B','wx2222222222222222','QGQ_WX_SECRET_B','app',true)");
    }
    @AfterEach void cleanup(){TenantContextHolder.clear();}
    List<TicketGoodsService.Dimension> dimensions(){return List.of(new TicketGoodsService.Dimension("演出场次",List.of("13:00","15:00")),new TicketGoodsService.Dimension("区域位置",List.of("贵宾席")));}
    TicketGoodsService.Variant variant(String time,int price,int stock,boolean enabled){return new TicketGoodsService.Variant(List.of(time,"贵宾席"),price,stock,enabled,"张",1,0,"");}
    TicketGoodsService.Save req(Long id,List<TicketGoodsService.Variant> variants,boolean apply,boolean overwrite,boolean enabled){
        String date=TicketScheduleService.now().toLocalDate().plusDays(3).toString();
        return new TicketGoodsService.Save(id,1L,"千古情","","现场取票",dimensions(),variants,date,date,120,apply,overwrite,enabled);
    }
    long save(TicketGoodsService.Save r){return tx.execute(s->service.save(r));}
    long count(String table){return number(db.one("SELECT COUNT(*) AS total FROM "+table),"total");}
    @Test void createsSeparateInventoryAndKeepsIdentityOnEdit(){
        long id=save(req(null,List.of(variant("13:00",18000,10,true),variant("15:00",20000,20,true)),true,false,true));
        assertEquals(2,count("ticket_product")); assertEquals(2,count("ticket_schedule"));
        assertTrue(catalog.products(1).isEmpty()); assertTrue(service.list(2).isEmpty());
        long product=number(db.one("SELECT product_id FROM ticket_goods_variant WHERE goods_id=? ORDER BY id LIMIT 1",id),"productId");
        save(req(id,List.of(variant("13:00",19000,12,true),variant("15:00",21000,21,false)),true,false,true));
        assertEquals(2,count("ticket_product")); assertEquals(2,count("ticket_schedule"));
        assertEquals(product,number(db.one("SELECT product_id FROM ticket_goods_variant WHERE goods_id=? ORDER BY id LIMIT 1",id),"productId"));
        assertEquals(18000,number(db.one("SELECT price FROM ticket_schedule WHERE product_id=?",product),"price"));
    }
    @Test void rejectsPublishWithoutDatesAndRollsBackWholeGroup(){
        assertThrows(RuntimeException.class,()->save(req(null,List.of(variant("13:00",18000,10,true)),false,false,true)));
        assertEquals(0,count("ticket_goods")); assertEquals(0,count("ticket_product")); assertEquals(0,count("ticket_goods_variant"));
    }
    @Test void rejectsStockBelowCommittedAndRollsBackOtherVariants(){
        long id=save(req(null,List.of(variant("13:00",18000,10,true),variant("15:00",20000,20,true)),true,false,true));
        db.update("UPDATE ticket_schedule SET sold=8 WHERE session_time='15:00'");
        assertThrows(RuntimeException.class,()->save(req(id,List.of(variant("13:00",99900,12,true),variant("15:00",99900,2,true)),true,true,true)));
        assertEquals(18000,number(db.one("SELECT price FROM ticket_schedule WHERE session_time='13:00'"),"price"));
        assertEquals(20000,number(db.one("SELECT price FROM ticket_product WHERE session_label LIKE '15:00%'"),"price"));
    }
    @Test void removedVariantsAreDisabledAndReusedOnRestore(){
        long id=save(req(null,List.of(variant("13:00",18000,10,true),variant("15:00",20000,20,true)),true,false,true));
        save(req(id,List.of(variant("13:00",18000,10,true)),false,false,true));
        assertEquals(1,number(db.one("SELECT COUNT(*) AS total FROM ticket_product WHERE enabled=true"),"total"));
        assertEquals(1,((List<?>)service.list(1).get(0).get("variants")).size());
        save(req(id,List.of(variant("13:00",18000,10,true),variant("15:00",20000,20,true)),false,false,true));
        assertEquals(2,count("ticket_product"));
    }
    @Test void cannotEditAnotherChannelOrTenant(){
        long id=save(req(null,List.of(variant("13:00",18000,10,true)),false,false,false));
        var r=req(id,List.of(variant("13:00",18000,10,true)),false,false,false);
        var foreign=new TicketGoodsService.Save(id,2L,r.name(),r.coverUrl(),r.description(),r.dimensions(),r.variants(),r.startDate(),r.endDate(),120,false,false,false);
        assertThrows(RuntimeException.class,()->save(foreign));
        TenantContextHolder.setTenantId(2L);assertThrows(RuntimeException.class,()->service.list(1));
    }
    @Test void groupedCalendarRejectsOtherSessionTimes(){
        long id=save(req(null,List.of(variant("13:00",18000,10,true)),true,false,true));
        long product=number(db.one("SELECT product_id FROM ticket_goods_variant WHERE goods_id=?",id),"productId");
        String date=TicketScheduleService.now().toLocalDate().plusDays(3).toString();
        assertThrows(RuntimeException.class,()->tx.execute(t->new TicketScheduleService(db).saveBatch(new TicketRequests.ScheduleBatch(1L,product,date,date,List.of("17:00"),List.of(1,2,3,4,5,6,7),100,10,0,true,false))));
        assertEquals(1,count("ticket_schedule"));
    }
    @Test void incompleteSpecsCanBeSavedAsDraft(){
        var r=new TicketGoodsService.Save(null,1L,"待补充商品","","现场取票",List.of(new TicketGoodsService.Dimension("演出场次",List.of())),List.of(),"","",120,false,false,false);
        long id=save(r);assertTrue(id>0);assertEquals(0,count("ticket_product"));assertEquals(1,service.list(1).size());
    }

}
