package cn.iocoder.yudao.module.ticket.service;

import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.JdbcUtils;
import org.springframework.stereotype.Repository;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.*;
import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception0;

/** JDBC always binds tenant explicitly; it does not run through the MyBatis tenant interceptor. */
@Repository
public class TicketStore {
    private final JdbcTemplate jdbc;
    @Value("${qgq.ticket.tenant-id:1}") private long platformTenant;
    public TicketStore(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public long tenant() {
        Long tenant = TenantContextHolder.getTenantId();
        require(tenant != null && tenant == platformTenant, "当前租户不能访问票务系统");
        return tenant;
    }
    public List<Map<String,Object>> list(String sql, Object... args) {
        return jdbc.query(sql, (rs, index) -> {
            Map<String,Object> row = new LinkedHashMap<>();
            for (int i=1; i<=rs.getMetaData().getColumnCount(); i++) {
                Object value=rs.getObject(i);
                // Connector/J returns DATETIME as LocalDateTime, while H2 and older
                // drivers return Timestamp. Keep the existing ticket row contract
                // without converting Beijing wall-clock values through a timezone.
                if(value instanceof LocalDateTime dateTime) value=Timestamp.valueOf(dateTime);
                row.put(JdbcUtils.convertUnderscoreNameToPropertyName(rs.getMetaData().getColumnLabel(i).toLowerCase(Locale.ROOT)), value);
            }
            return row;
        }, args);
    }
    public int update(String sql, Object... args) { return jdbc.update(sql,args); }
    public Map<String,Object> one(String sql, Object... args) {
        List<Map<String,Object>> rows = list(sql, args);
        require(rows.size() == 1, "记录不存在或不可访问");
        return rows.get(0);
    }
    public long insert(String sql, Object... args) {
        GeneratedKeyHolder key = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i=0; i<args.length; i++) statement.setObject(i+1, args[i]);
            return statement;
        }, key);
        return Objects.requireNonNull(key.getKey()).longValue();
    }
    public Map<String,Object> channel(String appid) {
        return one("SELECT * FROM ticket_channel WHERE tenant_id=? AND appid=? AND enabled=true", tenant(), appid);
    }
    public static long number(Map<String,Object> row, String key) { return ((Number)row.get(key)).longValue(); }
    public static String string(Map<String,Object> row, String key) { return Objects.toString(row.get(key), ""); }
    public static void require(boolean ok, String message) { if (!ok) throw exception0(400, message); }
}
