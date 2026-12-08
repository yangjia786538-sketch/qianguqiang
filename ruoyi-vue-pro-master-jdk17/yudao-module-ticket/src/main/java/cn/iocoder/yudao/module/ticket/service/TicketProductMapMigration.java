package cn.iocoder.yudao.module.ticket.service;

import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.*;

/** Additive, restart-safe image ownership upgrade. Never changes orders or inventory. */
final class TicketProductMapMigration {
    private final JdbcTemplate jdbc;
    TicketProductMapMigration(JdbcTemplate jdbc) { this.jdbc=jdbc; }
    private boolean hasColumn(String table,String column) {
        return Boolean.TRUE.equals(jdbc.execute((ConnectionCallback<Boolean>) connection -> {
            try(var columns=connection.getMetaData().getColumns(connection.getCatalog(),null,table,column)) {
                while(columns.next()) if(table.equalsIgnoreCase(columns.getString("TABLE_NAME")) && column.equalsIgnoreCase(columns.getString("COLUMN_NAME"))) return true;
                return false;
            }
        }));
    }
    private boolean add(String table,String column) {
        if(hasColumn(table,column)) return false;
        try { jdbc.execute("ALTER TABLE "+table+" ADD COLUMN "+column+" VARCHAR(500) NOT NULL DEFAULT ''"); return true; }
        catch(org.springframework.dao.DataAccessException error) { if(!hasColumn(table,column)) throw error; return false; }
    }
    void upgrade() {
        boolean goodsAdded=add("ticket_goods","map_url"), productAdded=add("ticket_product","map_url");
        add("ticket_goods","seat_map_url"); add("ticket_product","seat_map_url");
        // Only the initial column upgrade may copy an old channel image. Clearing
        // a product image must remain cleared after a later application restart.
        if(!goodsAdded && !productAdded) return;
        for(var channel:jdbc.queryForList("SELECT tenant_id,id,map_url FROM ticket_channel WHERE map_url<>''")) {
            Object tenant=channel.get("tenant_id"), id=channel.get("id");
            String url=Objects.toString(channel.get("map_url"),"");
            if(url.length()>500 || !url.matches(TicketRequests.IMAGE_URL)) continue;
            var goods=jdbc.queryForList("SELECT id FROM ticket_goods WHERE tenant_id=? AND channel_id=?",tenant,id);
            var legacy=jdbc.queryForList("SELECT p.id FROM ticket_product p WHERE p.tenant_id=? AND p.channel_id=? AND NOT EXISTS (SELECT 1 FROM ticket_goods_variant v WHERE v.tenant_id=p.tenant_id AND v.channel_id=p.channel_id AND v.product_id=p.id)",tenant,id);
            if(goodsAdded && goods.size()==1 && legacy.isEmpty()) jdbc.update("UPDATE ticket_goods SET map_url=? WHERE tenant_id=? AND channel_id=? AND id=? AND map_url=''",url,tenant,id,goods.get(0).get("id"));
            if(productAdded && legacy.size()==1 && goods.isEmpty()) jdbc.update("UPDATE ticket_product SET map_url=? WHERE tenant_id=? AND channel_id=? AND id=? AND map_url=''",url,tenant,id,legacy.get(0).get("id"));
        }
    }
}
