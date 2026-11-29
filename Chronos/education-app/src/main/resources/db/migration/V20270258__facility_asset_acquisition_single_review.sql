ALTER TABLE fm_asset_lifecycle_request
    DROP CONSTRAINT fm_asset_lifecycle_request_status_check,
    ADD CONSTRAINT fm_asset_lifecycle_request_status_check
        CHECK (
            status IN ('FIRST_REVIEW', 'SECOND_REVIEW', 'COMPLETED', 'REJECTED')
            OR (operation = 'ACQUIRE' AND status = 'PENDING_REVIEW')
        );
