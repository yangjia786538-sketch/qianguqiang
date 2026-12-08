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

class TicketProductMapsTest {
    TicketStore db; JdbcTemplate jdbc; TicketCatalogService catalog; TicketGoodsService goods; TransactionTemplate tx;
    String day=TicketScheduleService.now().toLocalDate().plusDays(4).toString();
    @BeforeEach void setup() {
        TenantContextHolder.setTenantId(1L);
        var source=new JdbcDataSource();source.setURL("jdbc:h2:mem:"+UUID.randomUUID()+";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
        new ResourceDatabasePopulator(new ClassPathResource("qgq-ticket.sql")).execute(source);
        jdbc=new JdbcTemplate(source);db=new TicketStore(jdbc);ReflectionTestUtils.setField(db,"platformTenant",1L);
        catalog=new TicketCatalogService(db,mock(TicketPaymentBinding.class));
        goods=new TicketGoodsService(db,catalog,new TicketScheduleService(db),new ObjectMapper());
        tx=new TransactionTemplate(new DataSourceTransactionManager(source));
        for(int i=1;i<=4;i++) db.update("INSERT INTO ticket_channel(id,tenant_id,name,appid,secret_env,pay_app_key,map_url,enabled) VALUES(?,1,?,?,'QGQ_WX_SECRET_A','app',?,true)",i,"C"+i,"wx"+String.valueOf(i).repeat(16),"https://example.com/channel-"+i+".png");
    }
    @AfterEach void cleanup(){TenantContextHolder.clear();}
    TicketGoodsService.Save request(Long id,long channel,String name,String map,String seats,boolean schedule) {
        return new TicketGoodsService.Save(id,channel,name,"","购票说明",List.of(new TicketGoodsService.Dimension("演出场次",List.of("13:00")),new TicketGoodsService.Dimension("区域位置",List.of("贵宾","尊宾"))),List.of(new TicketGoodsService.Variant(List.of("13:00","贵宾"),18000,10,true,"张",1,0,""),new TicketGoodsService.Variant(List.of("13:00","尊宾"),28000,20,true,"张",1,0,"")),day,day,0,schedule,false,true,map,seats);
    }
    long save(TicketGoodsService.Save r){return tx.execute(t->goods.save(r));}
    @SuppressWarnings("unchecked") List<Map<String,Object>> products(int channel){return (List<Map<String,Object>>)catalog.catalog("wx"+String.valueOf(channel).repeat(16)).get("products");}
    @Test void mapsAreSharedWithinGoodsAndIsolatedAcrossGoodsAndMiniPrograms() {
        long a=save(request(null,1,"演出A","https://example.com/a.png","https://example.com/a-seats.png",true));
        long b=save(request(null,1,"演出B","https://example.com/b.png","",true));
        save(request(null,2,"演出C","https://example.com/c.png","https://example.com/c-seats.png",true));
        assertEquals(4,products(1).size());
        for(var p:products(1)) {
            boolean first=number(p,"goodsId")==a;assertTrue(first || number(p,"goodsId")==b);
            assertEquals(first?"https://example.com/a.png":"https://example.com/b.png",p.get("mapUrl"));
            assertEquals(first?"https://example.com/a-seats.png":"",p.get("seatMapUrl"));
        }
        assertTrue(products(2).stream().allMatch(p->"https://example.com/c.png".equals(p.get("mapUrl"))));
        assertFalse(((Map<?,?>)catalog.catalog("wx1111111111111111").get("channel")).containsKey("mapUrl"));
    }
    @Test void omittedFieldsPreserveImagesAndExplicitEmptyClearsWithoutChangingSchedules() {
        long id=save(request(null,1,"演出","https://example.com/a.png","https://example.com/seats.png",true));
        var before=db.list("SELECT id,price,stock,held,sold FROM ticket_schedule ORDER BY id");
        save(request(id,1,"演出",null,null,false));assertEquals("https://example.com/a.png",goods.list(1).get(0).get("mapUrl"));
        save(request(id,1,"演出","","",false));assertTrue(products(1).stream().allMatch(p->"".equals(p.get("mapUrl")) && "".equals(p.get("seatMapUrl"))));
        assertEquals(before,db.list("SELECT id,price,stock,held,sold FROM ticket_schedule ORDER BY id"));
    }
    @Test void legacyProductUsesItsOwnImagesAndOldRequestsPreserveThem() {
        long id=catalog.saveProduct(new TicketRequests.Product(null,3L,"固定票","","说明","长期有效",10000,10,true,false,"","张",1,0,"","","https://example.com/p.png","https://example.com/p-seat.png"));
        catalog.saveProduct(new TicketRequests.Product(id,3L,"固定票","","说明","长期有效",10000,10,true));
        assertEquals("https://example.com/p-seat.png",products(3).get(0).get("seatMapUrl"));
        assertEquals("https://example.com/p.png",catalog.products(3).get(0).get("mapUrl"));
    }
    @Test void foreignChannelTenantAndInvalidUrlsCannotChangeImages() {
        long id=save(request(null,1,"演出","https://example.com/a.png","",true));
        assertThrows(RuntimeException.class,()->save(request(id,2,"演出","https://example.com/other.png","",false)));
        assertThrows(RuntimeException.class,()->save(request(id,1,"演出","javascript:alert(1)","",false)));
        assertThrows(RuntimeException.class,()->save(request(id,1,"演出","https://example.com/"+"x".repeat(500),"",false)));
        TenantContextHolder.setTenantId(2L);assertThrows(RuntimeException.class,()->goods.list(1));TenantContextHolder.setTenantId(1L);
        assertEquals("https://example.com/a.png",goods.list(1).get(0).get("mapUrl"));
    }
    @Test void inlineSessionUpdatesImagesWhileKeepingExistingInventory() {
        long id=save(request(null,1,"演出","https://example.com/a.png","",true));
        var sessions=new TicketSessionService(db,catalog,new TicketScheduleService(db),new ObjectMapper());
        var prices=sessions.prices(1,id,day).stream().map(p->new TicketSessionService.Price(number(p,"templateProductId"),(int)number(p,"price"),5)).toList();
        tx.execute(t->sessions.add(new TicketSessionService.Add(1,id,day,"18:00",0,prices,new TicketSessionService.Basic("演出","","说明","https://example.com/new.png","https://example.com/seats.png"))));
        assertTrue(products(1).stream().allMatch(p->"https://example.com/new.png".equals(p.get("mapUrl"))));
        assertEquals(10,number(db.one("SELECT stock FROM ticket_schedule WHERE session_time='13:00' ORDER BY id LIMIT 1"),"stock"));
    }
    @Test void migrationOnlyCopiesUniqueOwnershipAndNeverRestoresClearedImagesOnRestart() {
        long sole=save(request(null,1,"唯一门票","","",true));
        save(request(null,2,"门票A","","",true));save(request(null,2,"门票B","","",true));
        catalog.saveProduct(new TicketRequests.Product(null,3L,"唯一固定票","","说明","长期有效",10000,10,true));
        for(String table:List.of("ticket_goods","ticket_product")) for(String field:List.of("map_url","seat_map_url")) jdbc.execute("ALTER TABLE "+table+" DROP COLUMN "+field);
        var migration=new TicketProductMapMigration(jdbc);migration.upgrade();
        assertEquals("https://example.com/channel-1.png",goods.list(1).get(0).get("mapUrl"));
        assertTrue(goods.list(2).stream().allMatch(g->"".equals(g.get("mapUrl"))));
        assertEquals("https://example.com/channel-3.png",catalog.products(3).get(0).get("mapUrl"));
        db.update("UPDATE ticket_goods SET map_url='' WHERE id=?",sole);migration.upgrade();assertEquals("",goods.list(1).get(0).get("mapUrl"));
        assertTrue(products(1).stream().allMatch(p->"".equals(p.get("seatMapUrl"))));
    }
}
