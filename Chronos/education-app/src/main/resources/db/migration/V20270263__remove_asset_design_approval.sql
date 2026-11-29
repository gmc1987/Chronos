-- Retire the dedicated template without changing the already-applied Flyway history.
UPDATE wf_definition
SET status='DISABLED', last_update_by='SYSTEM', last_update_time=now()
WHERE flow_code='FACILITY_ASSET_DESIGN';

-- Definitions with historical instances must remain available for audit rendering.
CREATE TEMP TABLE unused_asset_design_definition ON COMMIT DROP AS
SELECT d.id FROM wf_definition d
WHERE d.flow_code='FACILITY_ASSET_DESIGN'
  AND NOT EXISTS (SELECT 1 FROM wf_instance i WHERE i.definition_id=d.id);

DELETE FROM wf_definition_acl WHERE definition_id IN (SELECT id FROM unused_asset_design_definition);
DELETE FROM wf_delegation WHERE definition_id IN (SELECT id FROM unused_asset_design_definition);
DELETE FROM wf_edge WHERE flow_id IN (SELECT id FROM unused_asset_design_definition);
DELETE FROM wf_node WHERE flow_id IN (SELECT id FROM unused_asset_design_definition);
DELETE FROM wf_review WHERE flow_id IN (SELECT id FROM unused_asset_design_definition);
DELETE FROM wf_definition WHERE id IN (SELECT id FROM unused_asset_design_definition);

-- Unlinked legacy submissions have no engine task to cancel.
UPDATE fm_asset_lifecycle_request SET status='TERMINATED'
WHERE operation='DESIGN' AND workflow_instance_id IS NULL AND status IN ('FIRST_REVIEW','SECOND_REVIEW');
