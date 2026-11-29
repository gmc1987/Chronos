CREATE TABLE fm_asset_mobile_intake (
    requested_by varchar(128) NOT NULL,
    client_key uuid NOT NULL,
    organization_id varchar(64) NOT NULL,
    request_id varchar(64) REFERENCES fm_asset_lifecycle_request(id) ON DELETE CASCADE,
    PRIMARY KEY (requested_by, client_key)
);

INSERT INTO t_portal_application (id,create_by,create_time,app_code,app_name,description,enabled,icon,open_mode,
    recommended,route_path,sort_order,required_permission,presentation_mode,native_feature_code)
VALUES ('asset-mobile-intake-application','SYSTEM',now(),'FACILITY_ASSET_INTAKE','拍照批量入库','拍摄同类资产并按数量提交入库审核',
    true,'Camera','INTERNAL',false,'/portal/facility/asset-intake',50,'facility:asset:manage','NATIVE','FACILITY_ASSET_INTAKE');
