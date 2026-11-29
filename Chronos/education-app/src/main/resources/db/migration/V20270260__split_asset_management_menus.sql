ALTER TABLE fm_asset ADD COLUMN deleted_at timestamp, ADD COLUMN deleted_by varchar(128);
CREATE INDEX fm_asset_active_organization_code ON fm_asset (organization_id, asset_code) WHERE deleted_at IS NULL;

INSERT INTO t_menu(id, create_by, create_time, menu_name, order_num, parent_id, path)
VALUES ('73000000-0000-4000-8000-000000000060', 'SYSTEM', now(), '资产管理', 65, NULL, '')
ON CONFLICT (id) DO NOTHING;

UPDATE t_menu
SET parent_id='73000000-0000-4000-8000-000000000060', menu_name='资产台账',
    path='/admin/assets/registry', order_num=1, last_update_by='SYSTEM', last_update_time=now()
WHERE path='/admin/facility/assets';

INSERT INTO t_menu(id, create_by, create_time, menu_name, order_num, parent_id, path)
SELECT item.id,'SYSTEM',now(),item.name,item.sort_order,'73000000-0000-4000-8000-000000000060',item.path
FROM (VALUES
 ('73000000-0000-4000-8000-000000000061','资产申请与审批',2,'/admin/assets/requests'),
 ('73000000-0000-4000-8000-000000000062','预防性保养',3,'/admin/assets/maintenance'),
 ('73000000-0000-4000-8000-000000000063','库存流水',4,'/admin/assets/inventory'),
 ('73000000-0000-4000-8000-000000000064','安全事件',5,'/admin/assets/incidents')
) AS item(id,name,sort_order,path)
ON CONFLICT (id) DO NOTHING;

-- Carry over navigation only for the operations the role could already access.
WITH role_permissions AS (
    SELECT role_id, permission_id FROM t_role_permission
    UNION
    SELECT role_id, permission_id FROM t_role_menu_permission
), access AS (
    SELECT rp.role_id, p.permission_code FROM role_permissions rp
    JOIN t_role role ON role.id=rp.role_id
    JOIN t_permission p ON p.id=rp.permission_id
), grants AS (
    SELECT role_id, '73000000-0000-4000-8000-000000000060' AS menu_id FROM t_role_menu
    WHERE menu_id IN (SELECT id FROM t_menu WHERE path='/admin/assets/registry')
    UNION
    SELECT access.role_id, m.id FROM access JOIN t_menu m ON m.path IN (
        '/admin/assets/registry','/admin/assets/requests','/admin/assets/maintenance','/admin/assets/inventory','/admin/assets/incidents')
    WHERE (access.permission_code='facility:asset:view' AND m.path<>'/admin/assets/inventory')
       OR (access.permission_code IN ('facility:asset:manage','facility:asset-lifecycle:review') AND m.path='/admin/assets/requests')
       OR (access.permission_code IN ('facility:material:view','facility:material:manage') AND m.path='/admin/assets/inventory'
           AND EXISTS (SELECT 1 FROM t_role_menu r JOIN t_menu asset ON asset.id=r.menu_id
                       WHERE r.role_id=access.role_id AND asset.path='/admin/assets/registry'))
)
INSERT INTO t_role_menu(role_id,menu_id)
SELECT role_id,menu_id FROM grants
UNION
SELECT role_id,'73000000-0000-4000-8000-000000000060' FROM grants
ON CONFLICT DO NOTHING;

UPDATE t_permission p SET menu_id=m.id, last_update_by='SYSTEM', last_update_time=now()
FROM (VALUES ('facility:asset-lifecycle:review','/admin/assets/requests'),
             ('facility:safety:manage','/admin/assets/incidents')) AS target(code,path)
JOIN t_menu m ON m.path=target.path
WHERE p.permission_code=target.code;

INSERT INTO t_role_menu_permission(role_id,menu_id,permission_id)
SELECT r.role_id,p.menu_id,r.permission_id
FROM t_role_menu_permission r JOIN t_permission p ON p.id=r.permission_id
WHERE p.permission_code IN ('facility:asset-lifecycle:review','facility:safety:manage') AND r.menu_id<>p.menu_id
ON CONFLICT DO NOTHING;

DELETE FROM t_role_menu_permission r USING t_permission p
WHERE p.id=r.permission_id AND p.permission_code IN ('facility:asset-lifecycle:review','facility:safety:manage')
  AND r.menu_id<>p.menu_id;
