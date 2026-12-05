package cn.iocoder.yudao.module.ticket.service;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class TicketScenicMapTest {
 TicketCatalogService service;
 @BeforeEach void setup(){TenantContextHolder.setTenantId(1L);var ds=new JdbcDataSource();ds.setURL("jdbc:h2:mem:"+UUID.randomUUID()+";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");new ResourceDatabasePopulator(new ClassPathResource("qgq-ticket.sql")).execute(ds);var db=new TicketStore(new JdbcTemplate(ds));ReflectionTestUtils.setField(db,"platformTenant",1L);var binding=mock(TicketPaymentBinding.class);when(binding.resolve(anyString(),any(),anyBoolean())).thenReturn("test");service=new TicketCatalogService(db,binding);}
 @AfterEach void cleanup(){TenantContextHolder.clear();}
 TicketRequests.Channel channel(Long id,String app,String map){return new TicketRequests.Channel(id,"景区",app,"","","","#123456",true,map);}
 @Test void independentMapsAreReturnedToEachMiniapp(){String a="wx1111111111111111",b="wx2222222222222222";service.saveChannel(channel(null,a,"https://example.com/a.png"));service.saveChannel(channel(null,b,"https://example.com/b.png"));assertEquals("https://example.com/a.png",((Map<?,?>)service.catalog(a).get("channel")).get("mapUrl"));assertEquals("https://example.com/b.png",((Map<?,?>)service.catalog(b).get("channel")).get("mapUrl"));}
 @Test void omittedFieldPreservesAndEmptyFieldClearsMap(){String app="wx1111111111111111";long id=service.saveChannel(channel(null,app,"https://example.com/a.png"));service.saveChannel(channel(id,app,null));assertEquals("https://example.com/a.png",service.channels().get(0).get("mapUrl"));service.saveChannel(channel(id,app,""));assertEquals("",((Map<?,?>)service.catalog(app).get("channel")).get("mapUrl"));}
 @Test void anotherTenantCannotEditMap(){long id=service.saveChannel(channel(null,"wx1111111111111111",""));TenantContextHolder.setTenantId(2L);assertThrows(RuntimeException.class,()->service.saveChannel(channel(id,"wx1111111111111111","https://example.com/a.png")));}
}
