CREATE TABLE fm_asset_stocktake_difference (
    id varchar(64) PRIMARY KEY DEFAULT gen_random_uuid()::text,
    review_id varchar(64) NOT NULL REFERENCES fm_asset_stocktake_review(id),
    asset_id varchar(64) NOT NULL,
    status varchar(16) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN','IN_PROGRESS','CLOSED')),
    work_order_id varchar(64) REFERENCES fm_asset_maintenance_order(id),
    resolution varchar(32),
    resolved_by varchar(128),
    resolved_at timestamptz,
    UNIQUE (review_id,asset_id)
);
CREATE INDEX fm_stocktake_difference_work_order ON fm_asset_stocktake_difference(work_order_id);
CREATE TABLE fm_asset_stocktake_difference_event (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    difference_id varchar(64) NOT NULL REFERENCES fm_asset_stocktake_difference(id),
    action varchar(32) NOT NULL,
    actor varchar(128) NOT NULL,
    note varchar(2000) NOT NULL,
    work_order_id varchar(64) REFERENCES fm_asset_maintenance_order(id),
    before_location varchar(600),
    after_location varchar(600),
    occurred_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX fm_stocktake_difference_history ON fm_asset_stocktake_difference_event(difference_id,id DESC);

-- Historical accepted rounds are immutable. Do not promote observations from refused or unfinished rounds.
INSERT INTO fm_asset_stocktake_difference(review_id,asset_id)
SELECT r.id,o.asset_id FROM fm_asset_stocktake_review r
JOIN fm_asset_stocktake_observation o ON o.group_id=r.group_id AND o.attempt=r.attempt
WHERE r.status='APPROVED' AND o.result IN ('DAMAGED','MISSING','OTHER');

INSERT INTO t_menu(id,menu_name,path,parent_id,order_num,create_by,create_time)
SELECT 'asset-stocktake-difference-menu','盘点差异处置','/admin/assets/stocktake-differences',
       parent_id,46,'SYSTEM',now()
FROM t_menu WHERE id='asset-stocktake-menu';
INSERT INTO t_role_menu(role_id,menu_id)
SELECT role_id,'asset-stocktake-difference-menu' FROM t_role_menu WHERE menu_id='asset-stocktake-menu'
ON CONFLICT DO NOTHING;
