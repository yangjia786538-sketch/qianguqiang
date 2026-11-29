-- Register navigation only. Product and sales-order services are not enabled yet.
-- Existing role assignments remain unchanged; super administrators see enabled menus.
SET NAMES utf8mb4;
START TRANSACTION;
INSERT INTO system_menu(name,permission,type,sort,parent_id,path,icon,component,component_name,status,visible,keep_alive,always_show)
SELECT '鸡蛋商城','',1,6,0,'/egg-mall','ep:shopping-bag','', 'EggMall',0,b'1',b'1',b'1'
WHERE NOT EXISTS(SELECT 1 FROM system_menu WHERE path='/egg-mall' AND parent_id=0 AND deleted=b'0');
SET @egg_mall=(SELECT id FROM system_menu WHERE path='/egg-mall' AND parent_id=0 AND deleted=b'0' LIMIT 1);
INSERT INTO system_menu(name,permission,type,sort,parent_id,path,icon,component,component_name,status,visible,keep_alive,always_show)
SELECT '精选好物','egg-mall:goods:query',2,1,@egg_mall,'goods','ep:goods','egg-mall/goods/index','EggMallGoods',0,b'1',b'1',b'0'
WHERE NOT EXISTS(SELECT 1 FROM system_menu WHERE parent_id=@egg_mall AND path='goods' AND deleted=b'0');
INSERT INTO system_menu(name,permission,type,sort,parent_id,path,icon,component,component_name,status,visible,keep_alive,always_show)
SELECT '销售订单','egg-mall:order:query',2,2,@egg_mall,'orders','ep:document','egg-mall/orders/index','EggMallOrders',0,b'1',b'1',b'0'
WHERE NOT EXISTS(SELECT 1 FROM system_menu WHERE parent_id=@egg_mall AND path='orders' AND deleted=b'0');
COMMIT;
