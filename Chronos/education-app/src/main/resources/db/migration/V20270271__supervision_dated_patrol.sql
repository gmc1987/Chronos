ALTER TABLE edu_supervision_assignment
    ADD COLUMN patrol_term_code varchar(128),
    ADD COLUMN patrol_occurrence_key varchar(160),
    ADD COLUMN patrol_department_id varchar(64),
    ADD COLUMN patrol_department_name varchar(100),
    ADD COLUMN patrol_snapshot text;

ALTER TABLE edu_supervision_assignment
    DROP CONSTRAINT ck_supervision_lesson_source,
    DROP CONSTRAINT IF EXISTS edu_supervision_assignment_plan_id_supervisor_id_schedule_e_key,
    ADD CONSTRAINT ck_supervision_lesson_source CHECK (
        (schedule_entry_id IS NOT NULL AND patrol_occurrence_key IS NULL
            AND observed_course IS NULL AND observed_location IS NULL
            AND observed_starts_at IS NULL AND observed_ends_at IS NULL)
        OR
        (((schedule_entry_id IS NULL AND patrol_occurrence_key IS NULL)
          OR (schedule_entry_id IS NOT NULL AND patrol_occurrence_key IS NOT NULL
              AND patrol_term_code IS NOT NULL AND patrol_snapshot IS NOT NULL))
          AND observed_course IS NOT NULL AND observed_location IS NOT NULL
          AND observed_starts_at IS NOT NULL AND observed_ends_at IS NOT NULL
          AND observed_starts_at < observed_ends_at)
    );

CREATE UNIQUE INDEX uq_supervision_legacy_schedule_assignment
    ON edu_supervision_assignment(plan_id, supervisor_id, schedule_entry_id)
    WHERE schedule_entry_id IS NOT NULL AND patrol_occurrence_key IS NULL;

CREATE UNIQUE INDEX uq_supervision_dated_patrol
    ON edu_supervision_assignment(plan_id, supervisor_id, patrol_occurrence_key)
    WHERE patrol_occurrence_key IS NOT NULL;

CREATE INDEX idx_supervision_patrol_report
    ON edu_supervision_assignment(school_id, patrol_term_code, campus_id, patrol_department_id)
    WHERE patrol_term_code IS NOT NULL;

ALTER TABLE edu_supervision_review ADD COLUMN rectification_snapshot text;
