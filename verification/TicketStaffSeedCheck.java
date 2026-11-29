import java.nio.file.*;
import java.sql.*;
import java.util.*;

class TicketStaffSeedCheck {
    static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
    static long count(Connection db, String sql) throws Exception {
        try (var statement = db.createStatement(); var rows = statement.executeQuery(sql)) { rows.next(); return rows.getLong(1); }
    }
    static Connection fixture() throws Exception {
        var db = DriverManager.getConnection("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL");
        try (var sql = db.createStatement()) {
            sql.execute("CREATE TABLE system_role(id BIGINT AUTO_INCREMENT PRIMARY KEY,name VARCHAR(30),code VARCHAR(100),sort INT,data_scope INT,status INT,type INT,remark VARCHAR(500),tenant_id BIGINT,deleted BOOLEAN DEFAULT FALSE)");
            sql.execute("CREATE TABLE system_menu(id BIGINT PRIMARY KEY,permission VARCHAR(100),status INT DEFAULT 0,deleted BOOLEAN DEFAULT FALSE)");
            sql.execute("CREATE TABLE system_role_menu(id BIGINT AUTO_INCREMENT PRIMARY KEY,role_id BIGINT,menu_id BIGINT,tenant_id BIGINT,deleted BOOLEAN DEFAULT FALSE)");
            sql.execute("CREATE TABLE system_user_role(user_id BIGINT,role_id BIGINT,tenant_id BIGINT)");
            sql.execute("INSERT INTO system_role(name,code,status,tenant_id) VALUES('owner','super_admin',0,1)");
            sql.execute("INSERT INTO system_user_role VALUES(1,1,1)");
            sql.execute("INSERT INTO system_menu(id,permission) VALUES(10,'ticket:order:query'),(11,'ticket:order:pickup'),(12,'ticket:config:update'),(13,'system:user:create')");
            sql.execute("INSERT INTO system_menu(id,permission,status) VALUES(14,'ticket:order:pickup',1)");
        }
        return db;
    }
    static void seed(Connection db, String source) throws Exception {
        db.setAutoCommit(false);
        try (var sql = db.createStatement()) {
            for (String statement : source.replaceAll("(?m)^--.*$", "").split(";")) {
                statement = statement.trim();
                // JDBC already carries Unicode; omit only MySQL client/session directives for H2.
                if (statement.isEmpty() || statement.startsWith("SET NAMES") || statement.equals("START TRANSACTION") || statement.equals("COMMIT")) continue;
                sql.execute(statement);
            }
            db.commit();
        } catch (Exception error) { db.rollback(); throw error; }
    }
    public static void main(String[] args) throws Exception {
        String source = Files.readString(Path.of(args[0]));
        try (var db = fixture()) {
            seed(db, source); seed(db, source);
            check(count(db, "SELECT COUNT(*) FROM system_role WHERE code='qgq_ticket_picker' AND tenant_id=1") == 1, "Duplicate role on repeated seed");
            check(count(db, "SELECT COUNT(*) FROM system_role_menu") == 2, "Pickup template must grant exactly two active menu entries");
            check(count(db, "SELECT COUNT(*) FROM system_role_menu rm JOIN system_menu m ON m.id=rm.menu_id WHERE m.permission NOT IN ('ticket:order:query','ticket:order:pickup')") == 0, "Unexpected configuration or account permission");
            check(count(db, "SELECT COUNT(*) FROM system_user_role WHERE user_id=1 AND role_id=1 AND tenant_id=1") == 1, "Owner account was reassigned");
            check(count(db, "SELECT COUNT(*) FROM system_user_role") == 1, "Seed assigned employee accounts automatically");
            System.out.println("PASS: repeatable seed, exactly two pickup permissions, no account assignments.");
        }
        try (var db = fixture(); var sql = db.createStatement()) {
            sql.execute("INSERT INTO system_role(name,code,status,tenant_id) VALUES('disabled','qgq_ticket_picker',1,1)");
            seed(db, source);
            check(count(db, "SELECT COUNT(*) FROM system_role WHERE code='qgq_ticket_picker' AND status=1") == 1, "Existing disabled role was silently enabled");
            System.out.println("PASS: existing role identity and disabled state are preserved.");
        }
        try (var db = fixture(); var sql = db.createStatement()) {
            sql.execute("INSERT INTO system_role(name,code,status,tenant_id) VALUES('other-tenant','qgq_ticket_picker',0,2)");
            seed(db, source);
            check(count(db, "SELECT COUNT(*) FROM system_role WHERE code='qgq_ticket_picker' AND tenant_id=1") == 1, "Local role was confused with another tenant's role");
            check(count(db, "SELECT COUNT(*) FROM system_role_menu WHERE tenant_id<>1") == 0, "Other tenant received grants");
            System.out.println("PASS: same role code in another tenant does not affect tenant 1.");
        }
    }
}
