ALTER TABLE edu_classroom
    ADD COLUMN scheduling_enabled boolean NOT NULL DEFAULT true,
    ADD COLUMN exam_enabled boolean NOT NULL DEFAULT true;

UPDATE edu_classroom
   SET scheduling_enabled = false, exam_enabled = false
 WHERE room_type IN ('OFFICE', 'STORAGE', 'MEETING', 'COMMON', 'OTHER');

UPDATE t_menu
   SET menu_name = '场地资源管理'
 WHERE path = '/admin/education/classroom-management';

UPDATE t_dict SET dict_name = '场地类型'
 WHERE dict_code = 'EDU_ROOM_TYPE' AND parent_id IS NULL;

INSERT INTO t_dict (id, create_by, create_time, dict_code, dict_name, dict_value, parent_id, status)
SELECT gen_random_uuid()::text, 'SYSTEM', CURRENT_TIMESTAMP, 'EDU_ROOM_TYPE',
       item.name, item.code, parent.id, 1
  FROM t_dict parent
 CROSS JOIN (VALUES ('OFFICE', '办公室'), ('STORAGE', '仓库'), ('MEETING', '会议室'),
                    ('COMMON', '公共空间'), ('OTHER', '其他场地')) item(code, name)
 WHERE parent.dict_code = 'EDU_ROOM_TYPE' AND parent.parent_id IS NULL
   AND NOT EXISTS (SELECT 1 FROM t_dict d WHERE d.parent_id = parent.id AND d.dict_value = item.code);

ALTER TABLE fm_asset ALTER COLUMN location TYPE varchar(600);
ALTER TABLE fm_asset
    ADD COLUMN venue_id varchar(64) REFERENCES edu_classroom(id),
    ADD COLUMN location_remark varchar(300);
CREATE INDEX idx_fm_asset_venue ON fm_asset(venue_id);

-- A school can use its own locations and its campuses. A campus can use its own locations only.
CREATE VIEW edu_asset_venue_option AS
SELECT c.id, c.room_code AS code, o.id AS campus_id,
       CASE WHEN o.organization_type = 'CAMPUS' THEN o.parent_org_id END AS school_id,
       c.enabled, c.room_name,
       concat_ws(' / ', o.organization_name, b.building_name, f.floor_no || '层',
                 CASE WHEN c.room_number = c.room_name THEN c.room_name
                      ELSE concat_ws(' ', c.room_number, c.room_name) END) AS path,
       concat_ws(' / ', o.organization_name, b.building_name, f.floor_no || '层', c.room_number) AS number_path,
       concat_ws(' / ', o.organization_name, b.building_name, f.floor_no || '层', c.room_name) AS name_path
  FROM edu_classroom c
  JOIN t_organization o ON o.id = c.campus_id
  JOIN edu_teaching_floor f ON f.id = c.floor_id
  JOIN edu_teaching_building b ON b.id = f.building_id AND b.campus_id = o.id;

-- Keep original location text. Backfill only unique exact matches within the asset's scope.
WITH matches AS (
    SELECT a.id, min(v.id) AS venue_id
      FROM fm_asset a
      JOIN edu_asset_venue_option v ON a.organization_id IN (v.campus_id, v.school_id) AND v.enabled
     WHERE a.deleted_at IS NULL AND a.venue_id IS NULL
       AND (lower(trim(a.location)) IN (lower(v.code), lower(v.room_name))
         OR regexp_replace(lower(trim(a.location)), '[[:space:]]*/[[:space:]]*', '/', 'g') IN
            (replace(lower(v.path), ' / ', '/'), replace(lower(v.number_path), ' / ', '/'),
             replace(lower(v.name_path), ' / ', '/')))
     GROUP BY a.id HAVING count(*) = 1
)
UPDATE fm_asset a SET venue_id = matches.venue_id FROM matches WHERE a.id = matches.id;
