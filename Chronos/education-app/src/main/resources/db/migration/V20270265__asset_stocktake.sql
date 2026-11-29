CREATE TABLE fm_asset_stocktake (
    id varchar(64) PRIMARY KEY,
    organization_id varchar(64) NOT NULL REFERENCES t_organization(id),
    title varchar(200) NOT NULL,
    department_id varchar(64),
    venue_id varchar(64),
    publish_at timestamptz NOT NULL,
    published_at timestamptz,
    created_by varchar(128) NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    status varchar(20) NOT NULL CHECK (status IN ('SCHEDULED','ACTIVE','COMPLETED','FAILED')),
    failure_reason varchar(300)
);
CREATE INDEX fm_asset_stocktake_org ON fm_asset_stocktake(organization_id, created_at DESC);
CREATE INDEX fm_asset_stocktake_due ON fm_asset_stocktake(publish_at) WHERE status='SCHEDULED';

CREATE TABLE fm_asset_stocktake_group (
    id varchar(64) PRIMARY KEY,
    stocktake_id varchar(64) NOT NULL REFERENCES fm_asset_stocktake(id),
    department_id varchar(64),
    department_name varchar(200),
    venue_id varchar(64),
    location varchar(600),
    claimant varchar(128),
    attempt integer NOT NULL DEFAULT 1 CHECK (attempt > 0),
    status varchar(20) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN','COUNTING','REVIEW','RECOUNT','APPROVED'))
);
CREATE INDEX fm_asset_stocktake_group_task ON fm_asset_stocktake_group(stocktake_id, status);

CREATE TABLE fm_asset_stocktake_item (
    group_id varchar(64) NOT NULL REFERENCES fm_asset_stocktake_group(id),
    asset_id varchar(64) NOT NULL,
    asset_code varchar(64) NOT NULL,
    asset_name varchar(200) NOT NULL,
    expected_status varchar(24) NOT NULL,
    PRIMARY KEY (group_id, asset_id)
);

CREATE TABLE fm_asset_stocktake_observation (
    group_id varchar(64) NOT NULL,
    asset_id varchar(64) NOT NULL,
    attempt integer NOT NULL,
    result varchar(20) NOT NULL CHECK (result IN ('IN_USE','DAMAGED','OTHER','MISSING')),
    remark varchar(500),
    scan_confirmed boolean NOT NULL,
    recorded_by varchar(128) NOT NULL,
    recorded_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (group_id, asset_id, attempt),
    FOREIGN KEY (group_id,asset_id) REFERENCES fm_asset_stocktake_item(group_id,asset_id)
);

CREATE TABLE fm_asset_stocktake_review (
    id varchar(64) PRIMARY KEY,
    group_id varchar(64) NOT NULL REFERENCES fm_asset_stocktake_group(id),
    attempt integer NOT NULL,
    submitted_by varchar(128) NOT NULL,
    submitted_at timestamptz NOT NULL DEFAULT now(),
    workflow_instance_id varchar(64) UNIQUE REFERENCES wf_instance(id),
    reviewer varchar(128),
    opinion varchar(2000),
    decided_at timestamptz,
    status varchar(20) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','APPROVED','REJECTED','CLOSED')),
    UNIQUE (group_id, attempt)
);

INSERT INTO form_definition(id,form_key,form_name,version,status,description,published_at,create_by,create_time)
VALUES ('asset-stocktake-form-v1','FACILITY_STOCKTAKE','资产盘点复核','v1','PUBLISHED','复核本轮盘点结果。',now(),'SYSTEM',now());

INSERT INTO wf_definition(id,flow_code,flow_name,category,version,description,entry_node_key,status,tags,
    config_json,main_form_id,manager_user,starter_scope_json,ai_assist_enabled,published_at,create_by,create_time)
VALUES ('asset-stocktake-workflow-v1','FACILITY_STOCKTAKE','资产盘点复核','GENERAL','v1','由盘点负责人提交，独立资产审核员复核。',
    'start','PUBLISHED','资产管理',lo_from_bytea(0,convert_to('{}','UTF8')),'asset-stocktake-form-v1','admin',
    lo_from_bytea(0,convert_to('{"type":"ALL"}','UTF8')),false,now(),'SYSTEM',now());

INSERT INTO wf_node(id,flow_id,node_key,node_name,node_type,executor,timeout_sec,retry_max,retry_interval_sec,
    input_schema,output_schema,properties_json,additional_form_ids,field_permissions_json,create_by,create_time)
SELECT 'asset-stocktake-node-'||key,'asset-stocktake-workflow-v1',key,name,type,'',0,0,0,
       lo_from_bytea(0,convert_to('{}','UTF8')),lo_from_bytea(0,convert_to('{}','UTF8')),
       lo_from_bytea(0,convert_to(properties,'UTF8')),lo_from_bytea(0,convert_to('[]','UTF8')),
       lo_from_bytea(0,convert_to('{}','UTF8')),'SYSTEM',now()
FROM (VALUES
    ('start','开始','START','{"position":{"x":80,"y":160}}'),
    ('review','盘点复核','APPROVAL','{"position":{"x":300,"y":160},"assigneeMode":"FORM_FIELD","assigneeValue":"assetReviewers","approvalMode":"SINGLE","claimRequired":true,"allowDelegation":false,"rejectPolicy":"TERMINATE","operations":{"return":false,"transfer":false,"addSign":false,"cc":false}}'),
    ('end','结束','END','{"position":{"x":540,"y":160}}')
) node(key,name,type,properties);

INSERT INTO wf_edge(id,flow_id,from_node_key,to_node_key,condition_expr,is_default,create_by,create_time)
VALUES ('asset-stocktake-edge-start','asset-stocktake-workflow-v1','start','review','',true,'SYSTEM',now()),
       ('asset-stocktake-edge-end','asset-stocktake-workflow-v1','review','end','',true,'SYSTEM',now());

INSERT INTO t_menu(id,menu_name,path,parent_id,order_num,create_by,create_time)
SELECT 'asset-stocktake-menu','资产盘点','/admin/assets/stocktakes',parent_id,45,'SYSTEM',now()
FROM t_menu WHERE path='/admin/assets/requests' LIMIT 1;

INSERT INTO t_role_menu(role_id,menu_id)
SELECT DISTINCT m.role_id,'asset-stocktake-menu' FROM t_role_menu m
JOIN t_menu t ON t.id=m.menu_id WHERE t.path IN ('/admin/assets/registry','/admin/assets/requests')
ON CONFLICT DO NOTHING;

INSERT INTO t_portal_application (id,create_by,create_time,app_code,app_name,description,enabled,icon,open_mode,
    recommended,route_path,sort_order,required_permission,presentation_mode,native_feature_code)
VALUES ('asset-stocktake-application','SYSTEM',now(),'FACILITY_STOCKTAKE','资产盘点','领取任务并扫码登记盘点结果',
    true,'Tickets','INTERNAL',false,'/portal/facility/asset-stocktakes',49,'facility:asset:manage','NATIVE','FACILITY_STOCKTAKE');

CREATE TABLE fm_asset_stocktake_observation_event (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    group_id varchar(64) NOT NULL,
    asset_id varchar(64) NOT NULL,
    attempt integer NOT NULL,
    result varchar(20) NOT NULL,
    remark varchar(500),
    scan_confirmed boolean NOT NULL,
    recorded_by varchar(128) NOT NULL,
    recorded_at timestamptz NOT NULL,
    FOREIGN KEY (group_id,asset_id,attempt) REFERENCES fm_asset_stocktake_observation(group_id,asset_id,attempt)
);

ALTER TABLE fm_asset
    ADD COLUMN last_stocktake_result varchar(20)
        CHECK (last_stocktake_result IN ('IN_USE','DAMAGED','OTHER','MISSING')),
    ADD COLUMN last_stocktake_at timestamptz;
