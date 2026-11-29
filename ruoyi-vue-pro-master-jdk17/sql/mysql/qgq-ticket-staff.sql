-- Optional staff identity for the local ticket platform (tenant 1).
-- Does not create employee accounts or change any user's assigned roles.
SET NAMES utf8mb4;
START TRANSACTION;
INSERT INTO system_role(name,code,sort,data_scope,status,type,remark,tenant_id)
SELECT '取票员','qgq_ticket_picker',3,1,0,2,'现场查订单和确认交票，不允许修改票价、小程序或支付设置。',1
WHERE NOT EXISTS(SELECT 1 FROM system_role WHERE code='qgq_ticket_picker' AND tenant_id=1 AND deleted=FALSE);
SET @qgq_picker=(SELECT id FROM system_role WHERE code='qgq_ticket_picker' AND tenant_id=1 AND deleted=FALSE LIMIT 1);
INSERT INTO system_role_menu(role_id,menu_id,tenant_id)
SELECT @qgq_picker,m.id,1 FROM system_menu m
WHERE m.permission IN ('ticket:order:query','ticket:order:pickup') AND m.deleted=FALSE AND m.status=0
AND @qgq_picker IS NOT NULL
AND NOT EXISTS(SELECT 1 FROM system_role_menu rm WHERE rm.role_id=@qgq_picker AND rm.menu_id=m.id AND rm.tenant_id=1 AND rm.deleted=FALSE);
COMMIT;
