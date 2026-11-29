ALTER TABLE fm_asset_lifecycle_request
    ADD COLUMN workflow_instance_id varchar(64) UNIQUE REFERENCES wf_instance(id),
    DROP CONSTRAINT fm_asset_lifecycle_request_status_check,
    ADD CONSTRAINT fm_asset_lifecycle_request_status_check CHECK (
        status IN ('FIRST_REVIEW','SECOND_REVIEW','COMPLETED','REJECTED','WITHDRAWN','TERMINATED')
        OR (operation='ACQUIRE' AND status='PENDING_REVIEW')
    );
CREATE INDEX fm_asset_workflow_backfill_idx ON fm_asset_lifecycle_request(requested_at,id)
    WHERE workflow_instance_id IS NULL AND status IN ('PENDING_REVIEW','FIRST_REVIEW','SECOND_REVIEW');

CREATE TEMPORARY TABLE asset_workflow_seed (kind varchar(16), title text, two_reviews boolean) ON COMMIT DROP;
INSERT INTO asset_workflow_seed VALUES ('ACQUIRE','资产入库',false), ('TRANSFER','资产调拨',true),
    ('RETIRE','资产报废',true), ('DESIGN','资产设计需求',true), ('FINAL','历史资产申请终审',false);

INSERT INTO form_definition(id,form_key,form_name,version,status,description,published_at,create_by,create_time)
SELECT md5('asset-workflow-form:'||kind),'FACILITY_ASSET_'||kind,title||'申请','v1','PUBLISHED',
       '业务明细来自资产申请。',now(),'SYSTEM',now() FROM asset_workflow_seed;

INSERT INTO form_field(id,form_id,field_key,field_label,field_type,sort_order,required,options_json,create_by,create_time)
SELECT md5('asset-workflow-field:'||kind||':'||key),md5('asset-workflow-form:'||kind),key,label,type,sort,
       true,lo_from_bytea(0,convert_to('[]','UTF8')),'SYSTEM',now()
FROM asset_workflow_seed CROSS JOIN (VALUES
    ('requestId','资产申请编号','TEXT',10), ('title','申请标题','TEXT',20),
    ('reason','申请说明','TEXTAREA',30), ('organization','申请机构','TEXT',40)
) field(key,label,type,sort);

INSERT INTO wf_definition(id,flow_code,flow_name,category,version,description,entry_node_key,status,tags,
    config_json,main_form_id,manager_user,starter_scope_json,ai_assist_enabled,published_at,create_by,create_time)
SELECT md5('asset-workflow:'||kind),'FACILITY_ASSET_'||kind,title||'审批','GENERAL','v1',
       '从资产管理发起，由有机构范围的独立审核员在流程中心处理。','start','PUBLISHED','资产管理',
       lo_from_bytea(0,convert_to('{}','UTF8')),md5('asset-workflow-form:'||kind),'admin',
       lo_from_bytea(0,convert_to('{"type":"ALL"}','UTF8')),false,now(),'SYSTEM',now()
FROM asset_workflow_seed;

INSERT INTO wf_node(id,flow_id,node_key,node_name,node_type,executor,timeout_sec,retry_max,retry_interval_sec,
    input_schema,output_schema,properties_json,additional_form_ids,field_permissions_json,create_by,create_time)
SELECT md5('asset-workflow-node:'||kind||':'||key),md5('asset-workflow:'||kind),key,
       CASE WHEN key='review' AND two_reviews THEN '资产初审' ELSE name END,type,'',0,0,0,
       lo_from_bytea(0,convert_to('{}','UTF8')),lo_from_bytea(0,convert_to('{}','UTF8')),
       lo_from_bytea(0,convert_to(properties,'UTF8')),lo_from_bytea(0,convert_to('[]','UTF8')),
       lo_from_bytea(0,convert_to(jsonb_build_object('permissions', (
           SELECT jsonb_object_agg(md5('asset-workflow-form:'||kind)||'.'||field,'READ')
           FROM unnest(ARRAY['requestId','title','reason','organization']) AS fields(field)
       ),'required',jsonb_build_object())::text,'UTF8')),'SYSTEM',now()
FROM asset_workflow_seed CROSS JOIN (VALUES
    ('start','开始','START','{"position":{"x":80,"y":160}}'),
    ('review','资产审核','APPROVAL','{"position":{"x":300,"y":160},"assigneeMode":"FORM_FIELD","assigneeValue":"assetReviewers","approvalMode":"SINGLE","claimRequired":true,"allowDelegation":false,"rejectPolicy":"TERMINATE","operations":{"return":false,"transfer":false,"addSign":false,"cc":false}}'),
    ('final_review','资产终审','APPROVAL','{"position":{"x":520,"y":160},"assigneeMode":"FORM_FIELD","assigneeValue":"assetReviewers","approvalMode":"SINGLE","claimRequired":true,"allowDelegation":false,"rejectPolicy":"TERMINATE","operations":{"return":false,"transfer":false,"addSign":false,"cc":false}}'),
    ('end','结束','END','{"position":{"x":740,"y":160}}')
) node(key,name,type,properties)
WHERE key<>'final_review' OR two_reviews;

INSERT INTO wf_edge(id,flow_id,from_node_key,to_node_key,condition_expr,is_default,create_by,create_time)
SELECT md5('asset-workflow-edge:'||kind||':'||source||':'||target),md5('asset-workflow:'||kind),
       source,target,'',true,'SYSTEM',now()
FROM asset_workflow_seed CROSS JOIN LATERAL (
    SELECT 'start' AS source,'review' AS target
    UNION ALL SELECT 'review',CASE WHEN two_reviews THEN 'final_review' ELSE 'end' END
    UNION ALL SELECT 'final_review','end' WHERE two_reviews
) route;

INSERT INTO t_role(id,role_code,role_name,description,built_in,status,create_by,create_time)
VALUES (md5('FACILITY_ASSET_REVIEWER'),'FACILITY_ASSET_REVIEWER','资产审核员','按所授权机构审核资产申请',true,1,'SYSTEM',now())
ON CONFLICT DO NOTHING;

INSERT INTO t_role_menu(role_id,menu_id)
SELECT role.id,menu.id FROM t_role role CROSS JOIN t_menu menu
WHERE role.role_code='FACILITY_ASSET_REVIEWER' AND menu.path='/admin/assets/requests'
ON CONFLICT DO NOTHING;

INSERT INTO t_role_permission(role_id,permission_id)
SELECT role.id,permission.id FROM t_role role CROSS JOIN t_permission permission
WHERE role.role_code='FACILITY_ASSET_REVIEWER' AND permission.permission_code IN ('facility:asset:view','facility:asset-lifecycle:review')
ON CONFLICT DO NOTHING;

-- Grant existing asset operators the inbox permissions their business role needs.
WITH role_permissions AS (
    SELECT role_id,permission_id FROM t_role_permission
    UNION SELECT role_id,permission_id FROM t_role_menu_permission
), asset_roles AS (
    SELECT DISTINCT r.id,p.permission_code
    FROM role_permissions rp JOIN t_role r ON r.id=rp.role_id JOIN t_permission p ON p.id=rp.permission_id
    WHERE p.permission_code IN ('facility:asset:manage','facility:asset-lifecycle:review')
)
INSERT INTO t_role_permission(role_id,permission_id)
SELECT DISTINCT a.id,p.id FROM asset_roles a JOIN t_permission p
    ON p.permission_code='workflow:instance:view'
    OR (a.permission_code='facility:asset-lifecycle:review' AND p.permission_code IN ('workflow:task:claim','workflow:task:approve','workflow:task:reject'))
ON CONFLICT DO NOTHING;
