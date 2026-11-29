alter table fm_asset
    add column asset_source varchar(64) not null default 'UNKNOWN',
    add column legacy_source_id varchar(64),
    add column department_name varchar(200),
    add column custodian_name varchar(128),
    add column custodian_position varchar(128),
    add column brand varchar(128),
    add column model_name varchar(128),
    add column specification varchar(300),
    add column asset_value numeric(16, 2),
    add column warranty_years integer,
    add column retirement_years integer,
    add column legacy_image_reference varchar(1000),
    add column remark varchar(1000),
    add column legacy_updated_at timestamp,
    add constraint ck_fm_asset_registry_values check (
        (asset_value is null or asset_value >= 0) and (warranty_years is null or warranty_years >= 0)
        and (retirement_years is null or retirement_years >= 0)
    );

create unique index uk_fm_asset_school_legacy_source on fm_asset (organization_id, legacy_source_id)
    where legacy_source_id is not null;

insert into t_dict (id, create_by, create_time, dict_code, dict_name, dict_value, parent_id, status)
select 'asset-registry-' || lower(code), 'SYSTEM', current_timestamp, code, name, null, null, 1
from (values ('FACILITY_ASSET_TYPE', '资产类型'), ('FACILITY_ASSET_STATUS', '资产状态'),
             ('FACILITY_ASSET_SOURCE', '资产来源')) as roots(code, name)
where not exists (select 1 from t_dict d where d.dict_code = roots.code and d.parent_id is null);

-- Preserve the original name of legacy classifications in the dictionary.
create temporary table asset_registry_category_map on commit drop as
with raw as (
    select category as original from fm_asset
    union
    select details #>> '{asset,category}' from fm_asset_lifecycle_request
        where operation = 'ACQUIRE' and status in ('FIRST_REVIEW', 'SECOND_REVIEW')
)
select original, case
    when btrim(original) = '教学设施' then 'TEACHING_FACILITY'
    when original ~ '^[A-Z][A-Z0-9_]{0,63}$' then original
    else 'LEGACY_' || upper(md5(original))
end as code
from raw where original is not null;

with options(dict_code, code, name) as (
    values ('FACILITY_ASSET_TYPE', 'TEACHING_FACILITY', '教学设施'),
           ('FACILITY_ASSET_TYPE', 'ELECTRICAL', '电气设备'),
           ('FACILITY_ASSET_STATUS', 'IN_SERVICE', '在用'),
           ('FACILITY_ASSET_STATUS', 'OUT_OF_SERVICE', '停用'),
           ('FACILITY_ASSET_STATUS', 'UNDER_REPAIR', '维修中'),
           ('FACILITY_ASSET_STATUS', 'RETIRED', '已报废'),
           ('FACILITY_ASSET_SOURCE', 'SELF_PURCHASED', '自购'),
           ('FACILITY_ASSET_SOURCE', 'UNKNOWN', '未登记')
    union all
    select 'FACILITY_ASSET_TYPE', code, min(original) from asset_registry_category_map
    where code not in ('TEACHING_FACILITY', 'ELECTRICAL') group by code
)
insert into t_dict (id, create_by, create_time, dict_code, dict_name, dict_value, parent_id, status)
select 'fm-asset-option-' || md5(options.dict_code || ':' || options.code), 'SYSTEM', current_timestamp,
       options.dict_code, options.name, options.code, root.id, 1
from options
join lateral (select id from t_dict where dict_code = options.dict_code and parent_id is null order by id limit 1) root on true
where not exists (select 1 from t_dict d where d.dict_code = options.dict_code and d.dict_value = options.code);

update fm_asset a set category = m.code
from asset_registry_category_map m where a.category = m.original and a.category <> m.code;
update fm_asset_lifecycle_request r set details = jsonb_set(r.details, '{asset,category}', to_jsonb(m.code))
from asset_registry_category_map m
where r.operation = 'ACQUIRE' and r.status in ('FIRST_REVIEW', 'SECOND_REVIEW')
  and r.details #>> '{asset,category}' = m.original and m.original <> m.code;
