ALTER TABLE edu_course_offering
    ADD COLUMN co_teacher_id varchar(64),
    ADD COLUMN co_teacher_name varchar(128),
    ADD CONSTRAINT ck_course_offering_distinct_teachers
        CHECK (co_teacher_id IS NULL OR (teacher_id IS NOT NULL AND co_teacher_id <> teacher_id));

CREATE INDEX idx_edu_course_offering_co_teacher
    ON edu_course_offering (co_teacher_id) WHERE co_teacher_id IS NOT NULL;
