-- 千古情增量脚本：先导入同一后端快照中的 ruoyi-vue-pro.sql，再执行本文件。
-- MySQL 8 / InnoDB. No live AppID, AppSecret or merchant credential is seeded.
CREATE TABLE IF NOT EXISTS ticket_channel (
 id BIGINT NOT NULL AUTO_INCREMENT, tenant_id BIGINT NOT NULL,
 name VARCHAR(60) NOT NULL, appid VARCHAR(32) NOT NULL, secret_env VARCHAR(100) NOT NULL,
 pay_app_key VARCHAR(64) NOT NULL, banner_url VARCHAR(500) NOT NULL DEFAULT '', map_url VARCHAR(500) NOT NULL DEFAULT '',
 theme_color VARCHAR(7) NOT NULL DEFAULT '#A52A2A', enabled BOOLEAN NOT NULL DEFAULT FALSE,
 PRIMARY KEY(id), UNIQUE KEY uk_channel_appid(appid), UNIQUE KEY uk_channel_tenant(tenant_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ticket_agreement_draft (
 tenant_id BIGINT NOT NULL, channel_id BIGINT NOT NULL, revision BIGINT NOT NULL,
 content_json MEDIUMTEXT NOT NULL, effective_date DATE, updated_at DATETIME NOT NULL,
 PRIMARY KEY (tenant_id,channel_id)
);
CREATE TABLE IF NOT EXISTS ticket_agreement_version (
 tenant_id BIGINT NOT NULL, channel_id BIGINT NOT NULL, version_no BIGINT NOT NULL,
 content_json MEDIUMTEXT NOT NULL, effective_date DATE NOT NULL, published_at DATETIME NOT NULL,
 published_by BIGINT NOT NULL, cancelled BOOLEAN NOT NULL DEFAULT FALSE,
 PRIMARY KEY (tenant_id,channel_id,version_no)
);
CREATE TABLE IF NOT EXISTS ticket_agreement_consent (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, tenant_id BIGINT NOT NULL, channel_id BIGINT NOT NULL,
 identity_id BIGINT NOT NULL, version_no BIGINT NOT NULL, accepted_at DATETIME NOT NULL,
 KEY idx_agreement_consent (tenant_id,channel_id,id),
 KEY idx_agreement_user (tenant_id,channel_id,identity_id,version_no)
);

CREATE TABLE IF NOT EXISTS ticket_home (
 tenant_id BIGINT NOT NULL, channel_id BIGINT NOT NULL,
 draft_json TEXT NOT NULL, published_json TEXT NOT NULL,
 revision BIGINT NOT NULL DEFAULT 0, published_version BIGINT NOT NULL DEFAULT 0,
 PRIMARY KEY(tenant_id,channel_id),
 CONSTRAINT fk_home_channel FOREIGN KEY(tenant_id,channel_id) REFERENCES ticket_channel(tenant_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ticket_identity (
 id BIGINT NOT NULL, tenant_id BIGINT NOT NULL, channel_id BIGINT NOT NULL, openid VARCHAR(128) NOT NULL,
 mobile VARCHAR(20) NOT NULL DEFAULT '', country_code VARCHAR(5) NOT NULL DEFAULT '', phone_verified_at DATETIME NULL,
 PRIMARY KEY(id), UNIQUE KEY uk_identity_openid(tenant_id,channel_id,openid),
 UNIQUE KEY uk_identity_tenant(tenant_id,id),
 CONSTRAINT fk_identity_channel FOREIGN KEY(tenant_id,channel_id) REFERENCES ticket_channel(tenant_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ticket_product (
 id BIGINT NOT NULL AUTO_INCREMENT, tenant_id BIGINT NOT NULL, channel_id BIGINT NOT NULL,
 name VARCHAR(80) NOT NULL, cover_url VARCHAR(500) NOT NULL DEFAULT '', description VARCHAR(2000) NOT NULL,
 session_label VARCHAR(80) NOT NULL, price INT NOT NULL, stock INT NOT NULL DEFAULT 0,
 held INT NOT NULL DEFAULT 0, sold INT NOT NULL DEFAULT 0, enabled BOOLEAN NOT NULL DEFAULT FALSE,
 scheduled BOOLEAN NOT NULL DEFAULT FALSE, area_name VARCHAR(40) NOT NULL DEFAULT '',
 unit VARCHAR(4) NOT NULL DEFAULT '张', adult_count INT NOT NULL DEFAULT 1, discount_count INT NOT NULL DEFAULT 0,
 eligibility VARCHAR(2000) NOT NULL DEFAULT '', experience VARCHAR(500) NOT NULL DEFAULT '',
 map_url VARCHAR(500) NOT NULL DEFAULT '', seat_map_url VARCHAR(500) NOT NULL DEFAULT '',
 PRIMARY KEY(id), UNIQUE KEY uk_product_tenant(tenant_id,id),
 CONSTRAINT ck_product_price CHECK(price>0),
 CONSTRAINT ck_product_stock CHECK(stock>=0 AND held>=0 AND sold>=0 AND stock>=held+sold),
 CONSTRAINT fk_product_channel FOREIGN KEY(tenant_id,channel_id) REFERENCES ticket_channel(tenant_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ticket_schedule (
 id BIGINT NOT NULL AUTO_INCREMENT, tenant_id BIGINT NOT NULL, channel_id BIGINT NOT NULL,
 product_id BIGINT NOT NULL, performance_date DATE NOT NULL, session_time VARCHAR(5) NOT NULL,
 price INT NOT NULL, stock INT NOT NULL DEFAULT 0, held INT NOT NULL DEFAULT 0, sold INT NOT NULL DEFAULT 0,
 sale_end_at DATETIME NOT NULL, enabled BOOLEAN NOT NULL DEFAULT TRUE,
 PRIMARY KEY(id), UNIQUE KEY uk_schedule_slot(tenant_id,product_id,performance_date,session_time),
 UNIQUE KEY uk_schedule_tenant(tenant_id,id), KEY idx_schedule_calendar(tenant_id,channel_id,performance_date),
 CONSTRAINT ck_schedule_price CHECK(price>0),
 CONSTRAINT ck_schedule_stock CHECK(stock>=0 AND held>=0 AND sold>=0 AND stock>=held+sold),
 CONSTRAINT fk_schedule_product FOREIGN KEY(tenant_id,product_id) REFERENCES ticket_product(tenant_id,id),
 CONSTRAINT fk_schedule_channel FOREIGN KEY(tenant_id,channel_id) REFERENCES ticket_channel(tenant_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ticket_support (
 id BIGINT NOT NULL AUTO_INCREMENT, tenant_id BIGINT NOT NULL, channel_id BIGINT NOT NULL,
 name VARCHAR(40) NOT NULL, kind VARCHAR(20) NOT NULL, contact_value VARCHAR(500) NOT NULL DEFAULT '',
 sort_order INT NOT NULL DEFAULT 0, enabled BOOLEAN NOT NULL DEFAULT FALSE,
 PRIMARY KEY(id), CONSTRAINT ck_support_kind CHECK(kind IN ('PHONE','WECHAT_QR','NATIVE')),
 CONSTRAINT fk_support_channel FOREIGN KEY(tenant_id,channel_id) REFERENCES ticket_channel(tenant_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ticket_order (
 id VARCHAR(40) NOT NULL, tenant_id BIGINT NOT NULL, channel_id BIGINT NOT NULL,
 identity_id BIGINT NOT NULL, product_id BIGINT NOT NULL, product_name VARCHAR(80) NOT NULL,
 session_label VARCHAR(80) NOT NULL, quantity INT NOT NULL, amount INT NOT NULL,
 request_key VARCHAR(64) NOT NULL, pay_app_key VARCHAR(64) NOT NULL, pay_channel_id BIGINT NOT NULL,
 appid VARCHAR(32) NOT NULL, pay_order_id BIGINT NULL,
 pickup_type VARCHAR(10) NOT NULL, pickup_suffix CHAR(6) NOT NULL,
 status VARCHAR(20) NOT NULL DEFAULT 'WAITING', picked_up BOOLEAN NOT NULL DEFAULT FALSE,
 simulated_payment BOOLEAN NOT NULL DEFAULT FALSE,
 created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP, expires_at DATETIME NOT NULL,
 synced_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP, paid_at DATETIME NULL,
 picked_at DATETIME NULL, picked_by BIGINT NULL,
 schedule_id BIGINT NULL, performance_date DATE NULL, session_time VARCHAR(5) NOT NULL DEFAULT '',
 unit VARCHAR(4) NOT NULL DEFAULT '张', adult_count INT NOT NULL DEFAULT 1, discount_count INT NOT NULL DEFAULT 0,
 eligibility VARCHAR(2000) NOT NULL DEFAULT '', experience VARCHAR(500) NOT NULL DEFAULT '',
 map_url VARCHAR(500) NOT NULL DEFAULT '', seat_map_url VARCHAR(500) NOT NULL DEFAULT '',
 refund_enabled BOOLEAN NOT NULL DEFAULT FALSE, refund_before_minutes INT NOT NULL DEFAULT 0, refund_fee_bps INT NOT NULL DEFAULT 0,
 refund_rule_text VARCHAR(1000) NOT NULL DEFAULT '此订单不支持自助退款，请联系客服',
 refund_status VARCHAR(20) NOT NULL DEFAULT 'NONE', refund_id VARCHAR(40) NULL, refund_amount INT NOT NULL DEFAULT 0,
 channel_name VARCHAR(60) NOT NULL DEFAULT '',
 guest_cipher VARCHAR(1600) NOT NULL DEFAULT '', guest_name_masked VARCHAR(60) NOT NULL DEFAULT '',
 guest_mobile_masked VARCHAR(20) NOT NULL DEFAULT '', guest_id_masked VARCHAR(30) NOT NULL DEFAULT '',
 PRIMARY KEY(id), UNIQUE KEY uk_order_tenant(tenant_id,id), UNIQUE KEY uk_order_request(tenant_id,identity_id,request_key),
 UNIQUE KEY uk_order_pay(pay_order_id), KEY idx_order_pickup(tenant_id,pickup_suffix,created_at),
 KEY idx_order_mine(tenant_id,identity_id,created_at), KEY idx_order_sync(tenant_id,status,synced_at),
 CONSTRAINT ck_order_quantity CHECK(quantity BETWEEN 1 AND 10), CONSTRAINT ck_order_amount CHECK(amount>0),
 CONSTRAINT ck_order_pickup_type CHECK(pickup_type IN ('PHONE','ID')),
 CONSTRAINT fk_order_channel FOREIGN KEY(tenant_id,channel_id) REFERENCES ticket_channel(tenant_id,id),
 CONSTRAINT fk_order_identity FOREIGN KEY(tenant_id,identity_id) REFERENCES ticket_identity(tenant_id,id),
 CONSTRAINT fk_order_product FOREIGN KEY(tenant_id,product_id) REFERENCES ticket_product(tenant_id,id),
 CONSTRAINT fk_order_schedule FOREIGN KEY(tenant_id,schedule_id) REFERENCES ticket_schedule(tenant_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ticket_pickup_log (
 id BIGINT NOT NULL AUTO_INCREMENT, tenant_id BIGINT NOT NULL, order_id VARCHAR(40) NOT NULL,
 operator_id BIGINT NOT NULL, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY(id), UNIQUE KEY uk_pickup_order(tenant_id,order_id),
 CONSTRAINT fk_pickup_order FOREIGN KEY(tenant_id,order_id) REFERENCES ticket_order(tenant_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;


CREATE TABLE IF NOT EXISTS ticket_goods (
 id BIGINT NOT NULL AUTO_INCREMENT, tenant_id BIGINT NOT NULL, channel_id BIGINT NOT NULL,
 name VARCHAR(60) NOT NULL, cover_url VARCHAR(500) NOT NULL DEFAULT '', description VARCHAR(2000) NOT NULL,
 map_url VARCHAR(500) NOT NULL DEFAULT '', seat_map_url VARCHAR(500) NOT NULL DEFAULT '',
 sales_text VARCHAR(12) NOT NULL DEFAULT '',
 dimensions TEXT NOT NULL, enabled BOOLEAN NOT NULL DEFAULT FALSE,
 PRIMARY KEY(id), UNIQUE KEY uk_goods_tenant(tenant_id,id), KEY idx_goods_channel(tenant_id,channel_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS ticket_goods_variant (
 id BIGINT NOT NULL AUTO_INCREMENT, tenant_id BIGINT NOT NULL, channel_id BIGINT NOT NULL,
 goods_id BIGINT NOT NULL, product_id BIGINT NOT NULL, spec_values VARCHAR(1000) NOT NULL, active BOOLEAN NOT NULL DEFAULT TRUE, variant_enabled BOOLEAN NOT NULL DEFAULT TRUE,
 PRIMARY KEY(id), UNIQUE KEY uk_goods_product(tenant_id,product_id), KEY idx_goods_variants(tenant_id,channel_id,goods_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ticket_refund_rule (
 id BIGINT NOT NULL AUTO_INCREMENT, tenant_id BIGINT NOT NULL, channel_id BIGINT NOT NULL, product_id BIGINT NOT NULL DEFAULT 0,
 enabled BOOLEAN NOT NULL DEFAULT FALSE, before_minutes INT NOT NULL DEFAULT 0, fee_bps INT NOT NULL DEFAULT 0,
 note VARCHAR(500) NOT NULL DEFAULT '', updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY(id), UNIQUE KEY uk_refund_rule(tenant_id,channel_id,product_id),
 CONSTRAINT ck_refund_rule CHECK(before_minutes>=0 AND fee_bps>=0 AND fee_bps<10000),
 CONSTRAINT fk_refund_rule_channel FOREIGN KEY(tenant_id,channel_id) REFERENCES ticket_channel(tenant_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ticket_refund (
 id VARCHAR(40) NOT NULL, tenant_id BIGINT NOT NULL, channel_id BIGINT NOT NULL, channel_name VARCHAR(60) NOT NULL,
 appid VARCHAR(32) NOT NULL, order_id VARCHAR(40) NOT NULL, identity_id BIGINT NOT NULL,
 amount INT NOT NULL, fee INT NOT NULL, reason VARCHAR(500) NOT NULL,
 status VARCHAR(20) NOT NULL DEFAULT 'APPLIED', review_note VARCHAR(500) NOT NULL DEFAULT '', reviewed_by BIGINT NULL,
 reviewed_at DATETIME NULL, pay_refund_id BIGINT NULL, simulated_payment BOOLEAN NOT NULL DEFAULT FALSE,
 error_message VARCHAR(500) NOT NULL DEFAULT '', created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 completed_at DATETIME NULL, synced_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY(id), UNIQUE KEY uk_refund_order(tenant_id,order_id), KEY idx_refund_sync(tenant_id,status,synced_at),
 CONSTRAINT ck_refund_amount CHECK(amount>0 AND fee>=0),
 CONSTRAINT fk_refund_order FOREIGN KEY(tenant_id,order_id) REFERENCES ticket_order(tenant_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ticket_refund_log (
 id BIGINT NOT NULL AUTO_INCREMENT, tenant_id BIGINT NOT NULL, refund_id VARCHAR(40) NOT NULL,
 action VARCHAR(30) NOT NULL, operator_id BIGINT NULL, note VARCHAR(500) NOT NULL DEFAULT '',
 created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY(id), CONSTRAINT fk_refund_log FOREIGN KEY(refund_id) REFERENCES ticket_refund(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ticket_guest_access_log (
 id BIGINT NOT NULL AUTO_INCREMENT, tenant_id BIGINT NOT NULL, order_id VARCHAR(40) NOT NULL,
 operator_id BIGINT NOT NULL, purpose VARCHAR(100) NOT NULL, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY(id), CONSTRAINT fk_guest_access_order FOREIGN KEY(tenant_id,order_id) REFERENCES ticket_order(tenant_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
