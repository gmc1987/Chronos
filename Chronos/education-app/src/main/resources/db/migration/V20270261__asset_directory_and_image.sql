ALTER TABLE fm_asset
    ADD COLUMN department_id varchar(64) REFERENCES t_organization_unit(id) ON DELETE SET NULL,
    ADD COLUMN custodian_position_id varchar(64) REFERENCES t_position(id) ON DELETE SET NULL,
    ADD COLUMN custodian_employee_id varchar(64) REFERENCES t_iam_employee(id) ON DELETE SET NULL,
    ADD COLUMN image_file_id varchar(64) REFERENCES t_managed_file(id);

CREATE INDEX fm_asset_directory_department_idx ON fm_asset(department_id) WHERE department_id IS NOT NULL;
CREATE INDEX fm_asset_directory_position_idx ON fm_asset(custodian_position_id) WHERE custodian_position_id IS NOT NULL;
CREATE INDEX fm_asset_directory_employee_idx ON fm_asset(custodian_employee_id) WHERE custodian_employee_id IS NOT NULL;
