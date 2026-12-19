-- Preserve year-grade IDs and their references while moving code uniqueness to the school.
ALTER TABLE edu_grade DROP CONSTRAINT edu_grade_grade_code_key;
ALTER TABLE edu_grade
    ADD CONSTRAINT uk_edu_grade_organization_code UNIQUE (organization_id, grade_code);

-- Unassigned historical rows keep a separate unique namespace.
CREATE UNIQUE INDEX uk_edu_grade_unassigned_code ON edu_grade (grade_code)
    WHERE organization_id IS NULL;
