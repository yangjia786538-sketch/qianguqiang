-- Add only payment configuration permissions; existing menus and role grants are preserved.
SET @ticket_menu=(SELECT id FROM system_menu WHERE component='ticket/index' AND deleted=b'0' ORDER BY id LIMIT 1);
INSERT INTO system_menu(name,permission,type,sort,parent_id)
SELECT '查看微信支付配置','ticket:payment:query',3,7,@ticket_menu
WHERE @ticket_menu IS NOT NULL AND NOT EXISTS(SELECT 1 FROM system_menu WHERE permission='ticket:payment:query' AND deleted=b'0');
INSERT INTO system_menu(name,permission,type,sort,parent_id)
SELECT '修改微信支付配置','ticket:payment:update',3,8,@ticket_menu
WHERE @ticket_menu IS NOT NULL AND NOT EXISTS(SELECT 1 FROM system_menu WHERE permission='ticket:payment:update' AND deleted=b'0');
