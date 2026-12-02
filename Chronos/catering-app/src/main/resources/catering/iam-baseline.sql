INSERT INTO t_role(id, create_by, create_time, role_code, role_name, status, built_in)
VALUES ('catering-platform-user', 'SYSTEM', current_timestamp, 'ROLE_PLATFORM_USER', '平台用户', 1, true)
ON CONFLICT (role_code) DO NOTHING;

INSERT INTO t_role_data_scope(id, create_by, create_time, role_id, scope_type)
SELECT 'catering-operator-all', 'SYSTEM', current_timestamp, r.id, 'ALL'
FROM t_role r WHERE r.role_code = 'SUPER_ADMIN' AND r.built_in
AND NOT EXISTS (SELECT 1 FROM t_role_data_scope s WHERE s.role_id = r.id AND s.scope_type = 'ALL')
ON CONFLICT (id) DO NOTHING;

INSERT INTO t_menu(id, create_by, create_time, menu_name, path, parent_id, order_num)
SELECT id, 'SYSTEM', current_timestamp, name, path, parent, sort_order
FROM (VALUES
    ('cat-menu-workspace', '餐饮供应链工作台', '/catering', NULL, 10),
    ('cat-menu-platform', '平台管理', NULL, NULL, 20),
    ('cat-menu-users', '用户管理', '/admin/users', 'cat-menu-platform', 10),
    ('cat-menu-roles', '角色管理', '/admin/roles', 'cat-menu-platform', 20),
    ('cat-menu-menus', '菜单管理', '/admin/menus', 'cat-menu-platform', 30),
    ('cat-menu-authorize', '权限管理', '/admin/permissions', 'cat-menu-platform', 40),
    ('cat-menu-permissions', '权限定义', '/admin/permission-definitions', 'cat-menu-platform', 50),
    ('cat-menu-dicts', '字典管理', '/admin/dicts', 'cat-menu-platform', 60),
    ('cat-menu-audit', '审计中心', '/admin/audit-logs', 'cat-menu-platform', 70),
    ('cat-menu-organizations', '平台机构', '/admin/organizations', 'cat-menu-platform', 80),
    ('cat-menu-directory', '组织架构管理', '/admin/directory', 'cat-menu-platform', 90)
) AS seeds(id, name, path, parent, sort_order)
ON CONFLICT (id) DO NOTHING;

WITH definitions(menu_id, prefix, feature, actions) AS (
    VALUES
    ('cat-menu-users', 'iam:user', '用户', ARRAY['view','create','update','disable','unlock','reset-password','force-logout']),
    ('cat-menu-roles', 'iam:role', '角色', ARRAY['view','create','update','delete']),
    ('cat-menu-menus', 'iam:menu', '菜单', ARRAY['view','create','update','delete']),
    ('cat-menu-authorize', 'iam:role', '角色授权', ARRAY['authorize']),
    ('cat-menu-permissions', 'iam:permission', '权限定义', ARRAY['view','create','update','disable','delete']),
    ('cat-menu-dicts', 'iam:dictionary', '字典', ARRAY['view','create','update','delete']),
    ('cat-menu-audit', 'iam:audit', '审计日志', ARRAY['view','export']),
    ('cat-menu-organizations', 'iam:organization', '平台机构', ARRAY['view','create','update','delete']),
    ('cat-menu-directory', 'iam:directory', '组织架构', ARRAY['view','create','update','delete','import','template'])
), actions AS (
    SELECT menu_id, prefix || ':' || action AS code, feature, action
    FROM definitions CROSS JOIN LATERAL unnest(actions) AS a(action)
)
INSERT INTO t_permission(id, create_by, create_time, permission_name, permission_code,
    permission_type, menu_id, action_type, status, built_in)
SELECT 'cat-perm-' || md5(code), 'SYSTEM', current_timestamp,
    CASE action
        WHEN 'view' THEN '查看' WHEN 'create' THEN '新增' WHEN 'update' THEN '编辑'
        WHEN 'delete' THEN '删除' WHEN 'disable' THEN '停用' WHEN 'unlock' THEN '解锁'
        WHEN 'reset-password' THEN '重置密码' WHEN 'force-logout' THEN '强制注销'
        WHEN 'authorize' THEN '配置' WHEN 'export' THEN '导出'
        WHEN 'import' THEN '导入' WHEN 'template' THEN '下载模板：'
    END || feature, code, 'MENU_ACTION', menu_id, upper(action), 1, true
FROM actions
ON CONFLICT (permission_code) DO NOTHING;

-- The catering endpoints enforce tenant roles in CateringTenantAccess and CateringTenantService.
-- Only platform operations are assigned to the global operator below.
INSERT INTO t_permission(id, create_by, create_time, permission_name, permission_code,
    permission_type, menu_id, action_type, status, built_in)
SELECT 'cat-perm-' || md5(code), 'SYSTEM', current_timestamp,
    name, code, 'API', 'cat-menu-workspace', action, 1, true
FROM (VALUES
    ('catering:tenant:view', '查看可访问集团', 'VIEW'),
    ('catering:tenant:create', '开通餐饮集团', 'CREATE'),
    ('catering:member:view', '查看集团成员', 'VIEW'),
    ('catering:member:create', '添加集团成员', 'CREATE'),
    ('catering:member:update', '维护集团成员授权', 'UPDATE'),
    ('catering:unit:view', '查看本集团经营组织', 'VIEW'),
    ('catering:unit:create', '新增本集团经营组织', 'CREATE')
) AS permissions(code, name, action)
ON CONFLICT (permission_code) DO NOTHING;

INSERT INTO t_role_menu(role_id, menu_id)
SELECT r.id, m.id FROM t_role r CROSS JOIN t_menu m
WHERE ((r.role_code = 'SUPER_ADMIN' AND r.built_in AND m.id LIKE 'cat-menu-%')
   OR (r.role_code = 'ROLE_PLATFORM_USER' AND m.id = 'cat-menu-workspace'))
AND NOT EXISTS (SELECT 1 FROM t_role_menu rm WHERE rm.role_id = r.id AND rm.menu_id = m.id)
ON CONFLICT DO NOTHING;

INSERT INTO t_role_permission(role_id, permission_id)
SELECT r.id, p.id FROM t_role r CROSS JOIN t_permission p
WHERE r.role_code = 'SUPER_ADMIN' AND r.built_in AND p.id LIKE 'cat-perm-%'
  AND p.permission_code NOT IN ('catering:unit:view', 'catering:unit:create')
ON CONFLICT DO NOTHING;

INSERT INTO t_role_permission(role_id, permission_id)
SELECT r.id, p.id FROM t_role r CROSS JOIN t_permission p
WHERE r.role_code = 'ROLE_PLATFORM_USER' AND p.permission_code = 'catering:tenant:view'
ON CONFLICT DO NOTHING;
