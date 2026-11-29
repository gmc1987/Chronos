CREATE TABLE fm_asset_acquisition_batch_item (
    request_id varchar(64) NOT NULL REFERENCES fm_asset_lifecycle_request(id),
    row_number integer NOT NULL CHECK (row_number > 0),
    asset_id varchar(64) NOT NULL UNIQUE REFERENCES fm_asset(id),
    PRIMARY KEY (request_id, row_number)
);
