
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
