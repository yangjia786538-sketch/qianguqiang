package cn.iocoder.yudao.module.ticket.service;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Additive upgrade for existing ticket databases; old orders remain real payments. */
@Component
public class TicketSchemaInitializer implements ApplicationRunner {
    private final JdbcTemplate jdbc;
    public TicketSchemaInitializer(JdbcTemplate jdbc) { this.jdbc=jdbc; }
    private boolean hasMarker() {
        Integer count=jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='ticket_order' AND column_name='simulated_payment'",Integer.class);
        return count!=null && count>0;
    }
    private boolean hasMapColumn() {
        Integer count=jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='ticket_channel' AND column_name='map_url'",Integer.class);
        return count!=null && count>0;
    }
    private boolean hasSalesTextColumn() {
        return Boolean.TRUE.equals(jdbc.execute((org.springframework.jdbc.core.ConnectionCallback<Boolean>) connection -> {
            try(var columns=connection.getMetaData().getColumns(connection.getCatalog(),null,"ticket_goods","sales_text")) {
                while(columns.next()) if("ticket_goods".equalsIgnoreCase(columns.getString("TABLE_NAME")) && "sales_text".equalsIgnoreCase(columns.getString("COLUMN_NAME"))) return true;
                return false;
            }
        }));
    }
    void upgradeGoodsSalesText() {
        if(hasSalesTextColumn()) return;
        try { jdbc.execute("ALTER TABLE ticket_goods ADD COLUMN sales_text VARCHAR(12) NOT NULL DEFAULT ''"); }
        catch(org.springframework.dao.DataAccessException error) { if(!hasSalesTextColumn()) throw error; }
    }
    void upgradeAgreements() {
        jdbc.execute("""
            CREATE TABLE IF NOT EXISTS ticket_agreement_draft (
             tenant_id BIGINT NOT NULL, channel_id BIGINT NOT NULL, revision BIGINT NOT NULL,
             content_json MEDIUMTEXT NOT NULL, effective_date DATE, updated_at DATETIME NOT NULL,
             PRIMARY KEY (tenant_id,channel_id)
            )
            """);
        jdbc.execute("""
            CREATE TABLE IF NOT EXISTS ticket_agreement_version (
             tenant_id BIGINT NOT NULL, channel_id BIGINT NOT NULL, version_no BIGINT NOT NULL,
             content_json MEDIUMTEXT NOT NULL, effective_date DATE NOT NULL, published_at DATETIME NOT NULL,
             published_by BIGINT NOT NULL, cancelled BOOLEAN NOT NULL DEFAULT FALSE,
             PRIMARY KEY (tenant_id,channel_id,version_no)
            )
            """);
        jdbc.execute("""
            CREATE TABLE IF NOT EXISTS ticket_agreement_consent (
             id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, tenant_id BIGINT NOT NULL, channel_id BIGINT NOT NULL,
             identity_id BIGINT NOT NULL, version_no BIGINT NOT NULL, accepted_at DATETIME NOT NULL,
             KEY idx_agreement_consent (tenant_id,channel_id,id),
             KEY idx_agreement_user (tenant_id,channel_id,identity_id,version_no)
            )
            """);
    }
    @Override public void run(ApplicationArguments args) {
        upgradeAgreements();
        jdbc.execute("CREATE TABLE IF NOT EXISTS ticket_goods (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, tenant_id BIGINT NOT NULL, channel_id BIGINT NOT NULL, name VARCHAR(60) NOT NULL, cover_url VARCHAR(500) NOT NULL DEFAULT '', description VARCHAR(2000) NOT NULL, dimensions TEXT NOT NULL, enabled BOOLEAN NOT NULL DEFAULT FALSE, UNIQUE KEY uk_goods_tenant(tenant_id,id), KEY idx_goods_channel(tenant_id,channel_id))");
        jdbc.execute("CREATE TABLE IF NOT EXISTS ticket_goods_variant (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, tenant_id BIGINT NOT NULL, channel_id BIGINT NOT NULL, goods_id BIGINT NOT NULL, product_id BIGINT NOT NULL, spec_values VARCHAR(1000) NOT NULL, active BOOLEAN NOT NULL DEFAULT TRUE, variant_enabled BOOLEAN NOT NULL DEFAULT TRUE, UNIQUE KEY uk_goods_product(tenant_id,product_id), KEY idx_goods_variants(tenant_id,channel_id,goods_id))");
        if(!hasMapColumn()) {
            try { jdbc.execute("ALTER TABLE ticket_channel ADD COLUMN map_url VARCHAR(500) NOT NULL DEFAULT ''"); }
            catch(org.springframework.dao.DataAccessException error) { if(!hasMapColumn()) throw error; }
        }
        new TicketProductMapMigration(jdbc).upgrade();
        upgradeGoodsSalesText();
        if(hasMarker()) return;
        try { jdbc.execute("ALTER TABLE ticket_order ADD COLUMN simulated_payment BOOLEAN NOT NULL DEFAULT FALSE"); }
        catch (org.springframework.dao.DataAccessException error) {
            // A second instance may have completed the same additive migration.
            if(!hasMarker()) throw error;
        }
    }
}
