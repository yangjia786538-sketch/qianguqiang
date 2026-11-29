import java.nio.file.*;
import java.sql.*;
import java.util.*;
import java.util.regex.*;

class PaymentSchemaCheck {
    static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    static void apply(Connection db, String source) throws Exception {
        try (var stmt = db.createStatement()) {
            for (String part : source.replaceAll("(?m)^--.*$", "").split(";")) {
                String sql = part.trim();
                if (sql.isEmpty() || sql.startsWith("SET NAMES")) continue;
                // Only client charset/engine/bit-literal syntax differs in H2's MySQL mode.
                stmt.execute(sql.replace(" ENGINE=InnoDB DEFAULT CHARSET=utf8mb4", "").replace("b'0'", "FALSE"));
            }
        }
    }
    public static void main(String[] args) throws Exception {
        String source = Files.readString(Path.of(args[0]));
        check(!Pattern.compile("(?i)\\b(DROP|TRUNCATE|DELETE|INSERT|ALTER|USE)\\b").matcher(source.replaceAll("(?m)^--.*$", "")).find(), "Unsafe bootstrap SQL");
        String[] objects = {"app/PayAppDO", "channel/PayChannelDO", "order/PayOrderDO", "order/PayOrderExtensionDO", "refund/PayRefundDO", "notify/PayNotifyTaskDO", "notify/PayNotifyLogDO"};
        try (var db = DriverManager.getConnection("jdbc:h2:mem:pay;MODE=MySQL;DATABASE_TO_LOWER=TRUE"); var stmt = db.createStatement()) {
            apply(db, source);
            stmt.execute("INSERT INTO pay_app(id,app_key,name,status,order_notify_url,refund_notify_url,tenant_id) VALUES(100,'preserved','微信支付测试',0,'https://example.test/order','https://example.test/refund',1)");
            // Partial initialization may be resumed without removing existing configuration.
            stmt.execute("DROP TABLE pay_notify_log");
            apply(db, source); apply(db, source);
            try (var rows = stmt.executeQuery("SELECT name FROM pay_app WHERE id=100 AND tenant_id=1")) {
                check(rows.next() && rows.getString(1).equals("微信支付测试"), "Existing payment configuration lost");
            }
            for (String object : objects) {
                String java = Files.readString(Path.of(args[1], object + ".java"));
                var table = Pattern.compile("@TableName\\((?:value = )?\"([^\"]+)\"").matcher(java);
                check(table.find(), "No table mapping for " + object);
                Set<String> columns = new HashSet<>();
                try (var rows = db.getMetaData().getColumns(null, null, table.group(1), null)) {
                    while (rows.next()) columns.add(rows.getString("COLUMN_NAME"));
                }
                var fields = Pattern.compile("private (?:Long|Integer|Double|String|LocalDateTime|PayClientConfig|Map<String, String>) (\\w+);").matcher(java);
                while (fields.find()) {
                    String column = fields.group(1).replaceAll("([a-z])([A-Z])", "$1_$2").toLowerCase(Locale.ROOT);
                    check(columns.contains(column), object + " missing mapped column " + column);
                }
                check(columns.containsAll(List.of("tenant_id", "creator", "updater", "create_time", "update_time", "deleted")), "Missing common columns on " + object);
            }
        }
        System.out.println("PASS: seven payment tables match mapped fields; repeated and partial bootstrap preserves Unicode configuration.");
    }
}
