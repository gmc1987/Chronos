CREATE INDEX fm_stocktake_open_difference_asset ON fm_asset_stocktake_difference(asset_id) WHERE status<>'CLOSED';

INSERT INTO t_menu(id,menu_name,path,parent_id,order_num,create_by,create_time)
SELECT 'asset-statistics-menu','资产统计看板','/admin/assets/statistics',parent_id,47,'SYSTEM',now()
FROM t_menu WHERE id='asset-stocktake-menu';
INSERT INTO t_role_menu(role_id,menu_id)
SELECT role_id,'asset-statistics-menu' FROM t_role_menu WHERE menu_id='asset-stocktake-menu'
ON CONFLICT DO NOTHING;
