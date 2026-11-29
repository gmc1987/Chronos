ALTER TABLE fm_asset_lifecycle_request
    DROP CONSTRAINT fm_asset_lifecycle_request_operation_check,
    DROP CONSTRAINT fm_asset_lifecycle_request_status_check,
    ADD CONSTRAINT fm_asset_lifecycle_request_operation_check
        CHECK (operation IN ('ACQUIRE','TRANSFER','RETIRE','DESIGN','ISSUE')),
    ADD CONSTRAINT fm_asset_lifecycle_request_status_check CHECK (
        status IN ('FIRST_REVIEW','SECOND_REVIEW','COMPLETED','REJECTED','WITHDRAWN','TERMINATED')
        OR (operation IN ('ACQUIRE','ISSUE') AND status='PENDING_REVIEW')
        OR (operation='ISSUE' AND status IN ('AWAITING_HANDOVER','AWAITING_RECEIPT'))
    ),
    ADD COLUMN issue_recipient_employee_id varchar(64),
    ADD COLUMN handed_over_by varchar(128),
    ADD COLUMN handed_over_at timestamptz,
    ADD COLUMN received_by varchar(128),
    ADD COLUMN received_at timestamptz;

CREATE UNIQUE INDEX fm_asset_open_issue ON fm_asset_lifecycle_request(asset_id)
    WHERE operation='ISSUE' AND status IN ('PENDING_REVIEW','AWAITING_HANDOVER','AWAITING_RECEIPT');
CREATE INDEX fm_asset_issue_by_recipient ON fm_asset_lifecycle_request(issue_recipient_employee_id,requested_at DESC)
    WHERE operation='ISSUE';

INSERT INTO form_definition(id,form_key,form_name,version,status,description,published_at,create_by,create_time)
VALUES ('asset-issue-form-v1','FACILITY_ASSET_ISSUE','资产出库申请','v1','PUBLISHED','出库核对单。',now(),'SYSTEM',now());

INSERT INTO form_field(id,form_id,field_key,field_label,field_type,sort_order,required,options_json,create_by,create_time)
SELECT 'asset-issue-field-'||key,'asset-issue-form-v1',key,label,type,sort,true,
       lo_from_bytea(0,convert_to('[]','UTF8')),'SYSTEM',now()
FROM (VALUES ('requestId','资产申请编号','TEXT',10),('title','申请标题','TEXT',20),
             ('reason','申请说明','TEXTAREA',30),('organization','申请机构','TEXT',40)) f(key,label,type,sort);

INSERT INTO wf_definition(id,flow_code,flow_name,category,version,description,entry_node_key,status,tags,
    config_json,main_form_id,manager_user,starter_scope_json,ai_assist_enabled,published_at,create_by,create_time)
VALUES ('asset-issue-workflow-v1','FACILITY_ASSET_ISSUE','资产出库审批','GENERAL','v1',
    '审核通过后登记交接，由领用人确认签收。','start','PUBLISHED','资产管理',
    lo_from_bytea(0,convert_to('{}','UTF8')),'asset-issue-form-v1','admin',
    lo_from_bytea(0,convert_to('{"type":"ALL"}','UTF8')),false,now(),'SYSTEM',now());

INSERT INTO wf_node(id,flow_id,node_key,node_name,node_type,executor,timeout_sec,retry_max,retry_interval_sec,input_schema,
    output_schema,properties_json,additional_form_ids,field_permissions_json,create_by,create_time)
SELECT 'asset-issue-node-'||key,'asset-issue-workflow-v1',key,name,type,'',0,0,0,
       lo_from_bytea(0,convert_to('{}','UTF8')),lo_from_bytea(0,convert_to('{}','UTF8')),
       lo_from_bytea(0,convert_to(properties,'UTF8')),lo_from_bytea(0,convert_to('[]','UTF8')),
       lo_from_bytea(0,convert_to(jsonb_build_object('permissions', (
           SELECT jsonb_object_agg('asset-issue-form-v1.'||field,'READ')
           FROM unnest(ARRAY['requestId','title','reason','organization']) AS fields(field)
       ),'required',jsonb_build_object())::text,'UTF8')),'SYSTEM',now()
FROM (VALUES ('start','开始','START','{"position":{"x":80,"y":160}}'),
    ('review','出库审核','APPROVAL','{"position":{"x":300,"y":160},"assigneeMode":"FORM_FIELD","assigneeValue":"assetReviewers","approvalMode":"SINGLE","claimRequired":true,"allowDelegation":false,"rejectPolicy":"TERMINATE","operations":{"return":false,"transfer":false,"addSign":false,"cc":false}}'),
    ('end','结束','END','{"position":{"x":520,"y":160}}')) n(key,name,type,properties);

INSERT INTO wf_edge(id,flow_id,from_node_key,to_node_key,condition_expr,is_default,create_by,create_time)
VALUES ('asset-issue-start-review','asset-issue-workflow-v1','start','review','',true,'SYSTEM',now()),
       ('asset-issue-review-end','asset-issue-workflow-v1','review','end','',true,'SYSTEM',now());

CREATE TABLE fm_asset_maintenance_order (
    id varchar(64) PRIMARY KEY,
    organization_id varchar(64) NOT NULL REFERENCES t_organization(id),
    asset_id varchar(64) NOT NULL REFERENCES fm_asset(id),
    asset_code varchar(64) NOT NULL,
    asset_name varchar(200) NOT NULL,
    title varchar(200) NOT NULL,
    description varchar(2000) NOT NULL,
    status varchar(24) NOT NULL CHECK (status IN ('OPEN','ASSIGNED','IN_PROGRESS','AWAITING_ACCEPTANCE','COMPLETED','CANCELLED')),
    technician_employee_id varchar(64),
    technician_name varchar(128),
    original_asset_status varchar(24),
    created_by varchar(128) NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX fm_asset_maintenance_active ON fm_asset_maintenance_order(asset_id)
    WHERE status NOT IN ('COMPLETED','CANCELLED');
CREATE INDEX fm_asset_maintenance_org ON fm_asset_maintenance_order(organization_id,created_at DESC,id);
CREATE INDEX fm_asset_maintenance_technician ON fm_asset_maintenance_order(technician_employee_id,created_at DESC,id);
CREATE TABLE fm_asset_maintenance_event (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_id varchar(64) NOT NULL REFERENCES fm_asset_maintenance_order(id),
    action varchar(24) NOT NULL,
    status varchar(24) NOT NULL,
    actor varchar(128) NOT NULL,
    note varchar(2000),
    photo_id varchar(64),
    occurred_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX fm_asset_maintenance_event_order ON fm_asset_maintenance_event(order_id,id DESC);

UPDATE t_menu SET menu_name='资产维保' WHERE path='/admin/assets/maintenance';
