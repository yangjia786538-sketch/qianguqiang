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
    private final java.time.LocalDate day=TicketScheduleService.now().toLocalDate().plusDays(3);
    private long priceFixture() {
        long id=save(req(null,List.of(variant("13:00",26000,10,true),variant("15:00",28000,20,true)),true,false,true));
        db.update("UPDATE ticket_schedule SET price=1,held=1,sold=2 WHERE session_time='13:00'");
        db.update("UPDATE ticket_schedule SET price=2 WHERE session_time='15:00'");
        return id;
    }
    private int applyPrices(long id,List<TicketGoodsService.PriceChange> selected) {
        return tx.execute(t->service.syncPrices(new TicketGoodsService.PriceSync(1,id,day,day,selected)));
    }
    @Test void priceSyncChangesOnlySelectedPricesAndPreservesSpecialDates() {
        long id=priceFixture();
        var rows=service.previewPrices(1,id,day,day);
        long productId=rows.get(0).productId();
        tx.execute(t->new TicketScheduleService(db).saveBatch(new TicketRequests.ScheduleBatch(1L,productId,
                day.plusDays(1).toString(),day.plusDays(1).toString(),List.of("13:00"),List.of(1,2,3,4,5,6,7),19800,51,45,true,false)));
        var summary=service.list(1).get(0);
        assertEquals(1,number(summary,"saleFromPrice"));
        assertEquals(3,number(summary,"differentPrices"));
        var before=db.list("SELECT * FROM ticket_schedule ORDER BY id");
        assertEquals(2,rows.size());
        assertEquals(1,applyPrices(id,List.of(rows.get(0))));
        before.get(0).put("price",26000);
        assertEquals(before,db.list("SELECT * FROM ticket_schedule ORDER BY id"));
        assertEquals(1,applyPrices(id,List.of(rows.get(1))));
        assertEquals(19800,number(service.list(1).get(0),"saleFromPrice"));
        assertTrue(service.previewPrices(1,id,day,day).isEmpty());
        assertThrows(RuntimeException.class,()->applyPrices(id,rows));
    }
    @Test void priceSyncRejectsStaleDuplicateAndArbitraryPricesAtomically() {
        long id=priceFixture();
        var rows=service.previewPrices(1,id,day,day);
        var first=rows.get(0);
        var forged=new TicketGoodsService.PriceChange(first.scheduleId(),first.productId(),first.date(),first.time(),1,99);
        assertThrows(RuntimeException.class,()->applyPrices(id,List.of(forged)));
        assertThrows(RuntimeException.class,()->applyPrices(id,List.of(first,first)));
        db.update("UPDATE ticket_schedule SET price=21000 WHERE session_time='15:00'");
        assertThrows(RuntimeException.class,()->applyPrices(id,rows));
        db.update("UPDATE ticket_product SET price=27000 WHERE id=?",first.productId());
        assertThrows(RuntimeException.class,()->applyPrices(id,List.of(first)));
        assertEquals(1,number(db.one("SELECT price FROM ticket_schedule WHERE id=?",first.scheduleId()),"price"));
    }
    @Test void priceSyncIgnoresClosedAndExpiredSlotsAndChecksOwnershipAndRange() {
        long id=priceFixture();
        var rows=service.previewPrices(1,id,day,day);
        assertThrows(RuntimeException.class,()->service.previewPrices(2,id,day,day));
        assertThrows(RuntimeException.class,()->service.previewPrices(1,id,day,day.plusDays(93)));
        assertThrows(RuntimeException.class,()->service.previewPrices(1,id,day,day.minusDays(1)));
        assertThrows(RuntimeException.class,()->tx.execute(t->service.syncPrices(
                new TicketGoodsService.PriceSync(1,id,day.plusDays(1),day.plusDays(1),rows))));
        db.update("UPDATE ticket_schedule SET enabled=false WHERE session_time='13:00'");
        db.update("UPDATE ticket_schedule SET sale_end_at=? WHERE session_time='15:00'",java.sql.Timestamp.valueOf(TicketScheduleService.now().minusDays(1)));
        assertTrue(service.previewPrices(1,id,day,day).isEmpty());
        assertThrows(RuntimeException.class,()->applyPrices(id,rows));
        assertNull(service.list(1).get(0).get("saleFromPrice"));
    }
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
    TicketSessionService sessions(){return new TicketSessionService(db,catalog,new TicketScheduleService(db),new ObjectMapper());}
    String sessionDay(){return TicketScheduleService.now().toLocalDate().plusDays(3).toString();}
    TicketSessionService.Add extra(long goods,String time,int price,int stock){
        long template=number(sessions().prices(1,goods,sessionDay()).get(0),"templateProductId");
        return new TicketSessionService.Add(1,goods,sessionDay(),time,0,List.of(new TicketSessionService.Price(template,price,stock)));
    }
    @Test void newSessionDefaultsToActualSameDayPriceInsteadOfPreset(){
        long id=save(req(null,List.of(variant("13:00",18000,10,true),variant("15:00",18000,20,true)),true,false,true));
        db.update("UPDATE ticket_schedule SET price=19500");
        var row=sessions().prices(1,id,sessionDay()).get(0);
        assertEquals(19500,number(row,"price")); assertEquals("day",row.get("source"));
    }
    @Test void differentSameDayPricesRequireAnExplicitChoice(){
        long id=save(req(null,List.of(variant("13:00",18000,10,true),variant("15:00",20000,20,true)),true,false,true));
        var row=sessions().prices(1,id,sessionDay()).get(0);
        assertNull(row.get("price")); assertEquals("mixed",row.get("source"));
        assertEquals(2,((List<?>)row.get("options")).size());
    }
    @Test void dayWithoutSchedulesFallsBackToPreset(){
        long id=save(req(null,List.of(variant("13:00",18000,10,true)),true,false,true));
        var row=sessions().prices(1,id,TicketScheduleService.now().toLocalDate().plusDays(4).toString()).get(0);
        assertEquals(18000,number(row,"price")); assertEquals("preset",row.get("source"));
    }
    @Test void addingSessionOnlyCreatesIndependentInventoryAndAllowsPriceOverride(){
        long id=save(req(null,List.of(variant("13:00",18000,10,true),variant("15:00",20000,20,true)),true,false,true));
        db.update("UPDATE ticket_schedule SET held=2,sold=3 WHERE session_time='13:00'");
        tx.execute(t->sessions().add(extra(id,"19:30",23500,7)));
        assertEquals(3,count("ticket_schedule")); assertEquals(3,count("ticket_product"));
        var old=db.one("SELECT * FROM ticket_schedule WHERE session_time='13:00'");
        assertEquals(18000,number(old,"price")); assertEquals(10,number(old,"stock")); assertEquals(2,number(old,"held")); assertEquals(3,number(old,"sold"));
        var added=db.one("SELECT * FROM ticket_schedule WHERE session_time='19:30'");
        assertEquals(23500,number(added,"price")); assertEquals(7,number(added,"stock")); assertEquals(0,number(added,"held")); assertEquals(0,number(added,"sold"));
        assertTrue(string(db.one("SELECT dimensions FROM ticket_goods WHERE id=?",id),"dimensions").contains("19:30"));
    }
    @Test void duplicateSessionCannotOverwriteExistingPriceOrStock(){
        long id=save(req(null,List.of(variant("13:00",18000,10,true)),true,false,true));
        assertThrows(RuntimeException.class,()->tx.execute(t->sessions().add(extra(id,"13:00",99900,99))));
        assertEquals(1,count("ticket_schedule"));
        assertEquals(18000,number(db.one("SELECT price FROM ticket_schedule"),"price"));
    }
    @Test void sessionCannotCopyAnotherChannelsTicketOrAcceptForeignPriceRow(){
        long id=save(req(null,List.of(variant("13:00",18000,10,true)),true,false,true));
        assertThrows(RuntimeException.class,()->sessions().prices(2,id,sessionDay()));
        var bad=new TicketSessionService.Add(1,id,sessionDay(),"19:30",0,List.of(new TicketSessionService.Price(999999,100,5)));
        assertThrows(RuntimeException.class,()->tx.execute(t->sessions().add(bad)));
        assertEquals(1,count("ticket_product")); assertEquals(1,count("ticket_schedule"));
    }
    @Test void duplicateInOneAreaRollsBackAllNewAreas(){
        var dims=List.of(new TicketGoodsService.Dimension("演出场次",List.of("13:00","19:30")),new TicketGoodsService.Dimension("区域位置",List.of("贵宾席","尊宾席")));
        var variants=List.of(variant("13:00",18000,10,true),new TicketGoodsService.Variant(List.of("13:00","尊宾席"),20000,20,true,"张",1,0,""),new TicketGoodsService.Variant(List.of("19:30","尊宾席"),22000,30,true,"张",1,0,""));
        long id=save(new TicketGoodsService.Save(null,1L,"千古情","","现场取票",dims,variants,sessionDay(),sessionDay(),0,true,false,true));
        var defaults=sessions().prices(1,id,sessionDay()); assertEquals(2,defaults.size());
        assertEquals(18000,number(defaults.get(0),"price")); assertNull(defaults.get(1).get("price"));
        var prices=defaults.stream().map(p->new TicketSessionService.Price(number(p,"templateProductId"),25000,5)).toList();
        assertThrows(RuntimeException.class,()->tx.execute(t->sessions().add(new TicketSessionService.Add(1,id,sessionDay(),"19:30",0,prices))));
        assertEquals(3,count("ticket_product")); assertEquals(3,count("ticket_schedule"));
        assertEquals(0,number(db.one("SELECT COUNT(*) AS total FROM ticket_product WHERE session_label='19:30 / 贵宾席'"),"total"));
    }
    @Test void inlineSessionSaveAlsoSavesBasicInformationWithoutChangingOldInventory(){
        long id=save(req(null,List.of(variant("13:00",18000,10,true)),true,false,true));
        var r=extra(id,"19:30",19500,7);
        tx.execute(t->sessions().add(new TicketSessionService.Add(r.channelId(),r.goodsId(),r.date(),r.time(),r.cutoffMinutes(),r.prices(),new TicketSessionService.Basic("新版千古情","","新的购票说明"))));
        assertEquals("新版千古情",string(db.one("SELECT name FROM ticket_goods WHERE id=?",id),"name"));
        assertEquals(18000,number(db.one("SELECT price FROM ticket_schedule WHERE session_time='13:00'"),"price"));
        assertEquals(10,number(db.one("SELECT stock FROM ticket_schedule WHERE session_time='13:00'"),"stock"));
        assertEquals(2,count("ticket_schedule"));
    }
    @Test void failedInlineSessionRollsBackBasicInformationToo(){
        long id=save(req(null,List.of(variant("13:00",18000,10,true)),true,false,true));
        var r=extra(id,"13:00",19500,7);
        assertThrows(RuntimeException.class,()->tx.execute(t->sessions().add(new TicketSessionService.Add(r.channelId(),r.goodsId(),r.date(),r.time(),r.cutoffMinutes(),r.prices(),new TicketSessionService.Basic("不应保存的新名称","","不应保存的说明")))));
        assertEquals("千古情",string(db.one("SELECT name FROM ticket_goods WHERE id=?",id),"name"));
        assertEquals(1,count("ticket_schedule"));
    }
    @Test void webRequestsBindExplicitNamesForListsSessionPricesAndOptionalOrderFilters() throws Exception {
        var c=mock(TicketCatalogService.class); var o=mock(TicketOrderService.class); var s=mock(TicketSessionService.class);
        var controller=new cn.iocoder.yudao.module.ticket.controller.admin.AdminTicketController(c,o);
        ReflectionTestUtils.setField(controller,"sessions",s);
        when(c.products(1)).thenReturn(List.of()); when(s.prices(1,9,sessionDay())).thenReturn(List.of());
        when(o.adminOrders(null,"123456",null,2,null,null)).thenReturn(List.of());
        var mvc=org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup(controller).build();
        assertEquals(200,mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/ticket/product/list").param("channelId","1")).andReturn().getResponse().getStatus());
        assertEquals(200,mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/ticket/goods/session-prices").param("channelId","1").param("goodsId","9").param("date",sessionDay())).andReturn().getResponse().getStatus());
        assertEquals(200,mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/ticket/order/list").param("suffix","123456").param("page","2")).andReturn().getResponse().getStatus());
        verify(c).products(1); verify(s).prices(1,9,sessionDay()); verify(o).adminOrders(null,"123456",null,2,null,null);
        assertEquals(200,mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/ticket/order/list")
            .param("channelId","3").param("orderNo","QGQ").param("productName","桂林")).andReturn().getResponse().getStatus());
        verify(o).adminOrders(3L,null,null,1,"QGQ","桂林");
    }
    @Test void incompleteSpecsCanBeSavedAsDraft(){
        var r=new TicketGoodsService.Save(null,1L,"待补充商品","","现场取票",List.of(new TicketGoodsService.Dimension("演出场次",List.of())),List.of(),"","",120,false,false,false);
        long id=save(r);assertTrue(id>0);assertEquals(0,count("ticket_product"));assertEquals(1,service.list(1).size());
    }

    TicketGoodsService.Save withSales(TicketGoodsService.Save r,String text) {
        return new TicketGoodsService.Save(r.id(),r.channelId(),r.name(),r.coverUrl(),r.description(),r.dimensions(),r.variants(),r.startDate(),r.endDate(),r.cutoffMinutes(),r.applySchedule(),r.overwrite(),r.enabled(),r.mapUrl(),r.seatMapUrl(),text);
    }
    @Test void salesDisplayIsSavedOncePerGoodsAndScopedToItsMiniProgram(){
        long id=save(withSales(req(null,List.of(variant("13:00",18000,10,true),variant("15:00",20000,20,true)),true,false,true)," 300+ "));
        assertEquals("300+",service.list(1).get(0).get("salesText"));
        @SuppressWarnings("unchecked") var products=(List<Map<String,Object>>)catalog.catalog("wx1111111111111111").get("products");
        assertEquals(2,products.size());
        assertTrue(products.stream().allMatch(p->"300+".equals(p.get("salesText"))));
        assertTrue(products.stream().allMatch(p->number(p,"goodsId")==id));
        assertEquals(0,number(db.one("SELECT SUM(sold) AS total FROM ticket_schedule"),"total"));
        assertTrue(service.list(2).isEmpty());
        assertTrue(((List<?>)catalog.catalog("wx2222222222222222").get("products")).isEmpty());
    }
    @Test void missingSalesFieldPreservesExistingDisplayAndExplicitBlankHidesIt(){
        long id=save(withSales(req(null,List.of(variant("13:00",18000,10,true)),true,false,true),"1.2万+"));
        save(req(id,List.of(variant("13:00",18000,10,true)),false,false,true));
        assertEquals("1.2万+",service.list(1).get(0).get("salesText"));
        save(withSales(req(id,List.of(variant("13:00",18000,10,true)),false,false,true),"  "));
        assertEquals("",service.list(1).get(0).get("salesText"));
        @SuppressWarnings("unchecked") var products=(List<Map<String,Object>>)catalog.catalog("wx1111111111111111").get("products");
        assertEquals("",products.get(0).get("salesText"));
    }
    @Test void invalidSalesDisplayIsRejectedWithoutChangingGoodsOrInventory(){
        long id=save(withSales(req(null,List.of(variant("13:00",18000,10,true)),true,false,true),"300+"));
        for(String invalid:List.of("-1","已售300","<b>30</b>","9".repeat(13))) {
            assertThrows(RuntimeException.class,()->save(withSales(req(id,List.of(variant("13:00",99000,99,true)),true,true,true),invalid)));
        }
        assertEquals("300+",service.list(1).get(0).get("salesText"));
        assertEquals(18000,number(db.one("SELECT price FROM ticket_schedule"),"price"));
        assertEquals(10,number(db.one("SELECT stock FROM ticket_schedule"),"stock"));
    }
    @Test void existingGoodsUpgradeStartsHiddenAndDoesNotResetSavedDisplayOnRestart(){
        long id=save(req(null,List.of(variant("13:00",18000,10,true)),false,false,false));
        db.update("ALTER TABLE ticket_goods DROP COLUMN sales_text");
        var jdbc=(JdbcTemplate)ReflectionTestUtils.getField(db,"jdbc");
        var initializer=new TicketSchemaInitializer(jdbc);
        initializer.upgradeGoodsSalesText();
        assertEquals("",service.list(1).get(0).get("salesText"));
        db.update("UPDATE ticket_goods SET sales_text='300+' WHERE id=?",id);
        initializer.upgradeGoodsSalesText();
        assertEquals("300+",service.list(1).get(0).get("salesText"));
        assertEquals(1,count("ticket_goods"));
    }
    @Test void addingSessionAlsoSavesSalesDisplayAndOldClientsKeepIt(){
        long id=save(withSales(req(null,List.of(variant("13:00",18000,10,true)),true,false,true),"300+"));
        var r=extra(id,"19:30",19500,7);
        tx.execute(t->sessions().add(new TicketSessionService.Add(r.channelId(),r.goodsId(),r.date(),r.time(),r.cutoffMinutes(),r.prices(),new TicketSessionService.Basic("千古情","","购票说明",null,null,"1万+"))));
        assertEquals("1万+",service.list(1).get(0).get("salesText"));
        var second=extra(id,"20:30",19500,7);
        tx.execute(t->sessions().add(new TicketSessionService.Add(second.channelId(),second.goodsId(),second.date(),second.time(),second.cutoffMinutes(),second.prices(),new TicketSessionService.Basic("千古情","","购票说明"))));
        assertEquals("1万+",service.list(1).get(0).get("salesText"));
    }

}
