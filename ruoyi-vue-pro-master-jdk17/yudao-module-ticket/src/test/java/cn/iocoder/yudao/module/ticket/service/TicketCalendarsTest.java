package cn.iocoder.yudao.module.ticket.service;

import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.util.ReflectionTestUtils;
import java.time.YearMonth;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class TicketCalendarsTest {
    private TicketScheduleService schedules;
    private final String app="wx1111111111111111";
    private final YearMonth month=YearMonth.from(TicketScheduleService.now()).plusMonths(1);

    @BeforeEach void setup() {
        TenantContextHolder.setTenantId(1L);
        var ds=new JdbcDataSource();
        ds.setURL("jdbc:h2:mem:"+UUID.randomUUID()+";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
        new ResourceDatabasePopulator(new ClassPathResource("qgq-ticket.sql")).execute(ds);
        var db=new TicketStore(new JdbcTemplate(ds));
        ReflectionTestUtils.setField(db,"platformTenant",1L);
        schedules=new TicketScheduleService(db);
        db.update("INSERT INTO ticket_channel(id,tenant_id,name,appid,secret_env,pay_app_key,enabled) VALUES(1,1,'A',?,'A','a',true),(2,1,'B','wx2222222222222222','B','b',true)",app);
        for(int i=1;i<=6;i++) {
            db.update("INSERT INTO ticket_product(id,tenant_id,channel_id,name,description,session_label,price,stock,enabled,scheduled) VALUES(?,1,?,'A','D',?,100,10,?,?)",
                    i,i==3?2:1,"slot"+i,i!=4,i!=5);
        }
        for(int i=1;i<=4;i++) {
            db.update("INSERT INTO ticket_schedule(tenant_id,channel_id,product_id,performance_date,session_time,price,stock,held,sold,sale_end_at,enabled) VALUES(1,1,?,?,?, ?,10,2,3,?,?)",
                    i==2?2:1,month.atDay(i),"1"+i+":00",100*i,i==3?TicketScheduleService.now().minusDays(1):month.atDay(i).atTime(12,0),i!=4);
        }
    }
    @AfterEach void clean(){TenantContextHolder.clear();}

    @Test void sameRowsAsSingleReadsWithoutExposingStock() {
        var batch=schedules.calendars(app,List.of(2L,1L,6L),month.toString());
        var rows=(List<?>)batch.get("rows");
        assertEquals(2,rows.size());
        for(int i=0;i<2;i++){
            var row=(Map<?,?>)rows.get(i);
            assertEquals(((List<?>)schedules.calendar(app,i+1,month.toString()).get("rows")).get(0),row);
            assertEquals(5,((Number)row.get("available")).intValue());
            assertEquals((i+1)*100,((Number)row.get("price")).intValue());
            assertTrue(Collections.disjoint(row.keySet(),List.of("stock","held","sold")));
        }
        assertTrue(schedules.adminList(1,1,month.toString()).get(0).containsKey("stock"));
    }
    @Test void rejectsMixedChannelsDisabledDuplicatesAndOutOfBounds() {
        for(var ids:List.of(List.<Long>of(),List.of(1L,3L),List.of(1L,4L),List.of(5L),List.of(1L,1L),List.of(0L),
                java.util.stream.LongStream.rangeClosed(1,41).boxed().toList())) {
            assertThrows(RuntimeException.class,()->schedules.calendars(app,ids,month.toString()));
        }
        assertThrows(RuntimeException.class,()->schedules.calendars(app,List.of(1L),month.plusMonths(13).toString()));
        TenantContextHolder.setTenantId(2L);
        assertThrows(RuntimeException.class,()->schedules.calendars(app,List.of(1L),month.toString()));
    }
}
