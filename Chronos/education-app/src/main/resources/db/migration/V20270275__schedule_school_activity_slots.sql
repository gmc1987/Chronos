ALTER TABLE edu_schedule_policy
    ADD COLUMN activity_slots jsonb NOT NULL DEFAULT '[]'::jsonb;

ALTER TABLE edu_schedule_policy
    ADD COLUMN report_daily_gaps boolean NOT NULL DEFAULT false;
