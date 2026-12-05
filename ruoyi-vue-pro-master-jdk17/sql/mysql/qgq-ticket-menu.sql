-- Additive, repeatable menu registration. Grant these menus to the intended roles in the admin UI.
-- No role, user, or tenant permissions are granted automatically by this script.
-- Docker executes each init file in a new mysql client session.
SET NAMES utf8mb4;
INSERT INTO system_menu(name,permission,type,sort,parent_id,path,icon,component,component_name,status,visible,keep_alive,always_show)
SELECT '千古情票务','ticket:order:query',2,5,0,'/tickets','ep:ticket','ticket/index','TicketWorkbench',0,b'1',b'0',b'1'
WHERE NOT EXISTS(SELECT 1 FROM system_menu WHERE component='ticket/index' AND deleted=b'0');

SET @ticket_menu=(SELECT id FROM system_menu WHERE component='ticket/index' AND deleted=b'0' LIMIT 1);
INSERT INTO system_menu(name,permission,type,sort,parent_id)
SELECT '查看小程序配置','ticket:config:query',3,1,@ticket_menu
WHERE NOT EXISTS(SELECT 1 FROM system_menu WHERE permission='ticket:config:query' AND deleted=b'0');
INSERT INTO system_menu(name,permission,type,sort,parent_id)
SELECT '修改小程序配置','ticket:config:update',3,2,@ticket_menu
WHERE NOT EXISTS(SELECT 1 FROM system_menu WHERE permission='ticket:config:update' AND deleted=b'0');
INSERT INTO system_menu(name,permission,type,sort,parent_id)
SELECT '确认现场取票','ticket:order:pickup',3,3,@ticket_menu
WHERE NOT EXISTS(SELECT 1 FROM system_menu WHERE permission='ticket:order:pickup' AND deleted=b'0');

-- Repair labels imported earlier through a latin1 client; leave routing and grants intact.
UPDATE system_menu SET name='千古情票务' WHERE component='ticket/index' AND deleted=b'0';
UPDATE system_menu SET name='查看小程序配置' WHERE permission='ticket:config:query' AND deleted=b'0';
UPDATE system_menu SET name='修改小程序配置' WHERE permission='ticket:config:update' AND deleted=b'0';
UPDATE system_menu SET name='确认现场取票' WHERE permission='ticket:order:pickup' AND deleted=b'0';

INSERT INTO system_menu(name,permission,type,sort,parent_id)
SELECT '查看票务退款','ticket:refund:query',3,4,@ticket_menu
WHERE @ticket_menu IS NOT NULL AND NOT EXISTS(SELECT 1 FROM system_menu WHERE permission='ticket:refund:query' AND deleted=b'0');
INSERT INTO system_menu(name,permission,type,sort,parent_id)
SELECT '审核票务退款','ticket:refund:review',3,5,@ticket_menu
WHERE @ticket_menu IS NOT NULL AND NOT EXISTS(SELECT 1 FROM system_menu WHERE permission='ticket:refund:review' AND deleted=b'0');

INSERT INTO system_menu(name,permission,type,sort,parent_id)
SELECT '核验完整游客信息','ticket:order:visitor',3,6,@ticket_menu
WHERE @ticket_menu IS NOT NULL AND NOT EXISTS(SELECT 1 FROM system_menu WHERE permission='ticket:order:visitor' AND deleted=b'0');

INSERT INTO system_menu(name,permission,type,sort,parent_id)
SELECT '查看微信支付配置','ticket:payment:query',3,7,@ticket_menu
WHERE @ticket_menu IS NOT NULL AND NOT EXISTS(SELECT 1 FROM system_menu WHERE permission='ticket:payment:query' AND deleted=b'0');
INSERT INTO system_menu(name,permission,type,sort,parent_id)
SELECT '修改微信支付配置','ticket:payment:update',3,8,@ticket_menu
WHERE @ticket_menu IS NOT NULL AND NOT EXISTS(SELECT 1 FROM system_menu WHERE permission='ticket:payment:update' AND deleted=b'0');
