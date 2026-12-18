ALTER TABLE edu_course_offering ADD COLUMN teacher_optional boolean NOT NULL DEFAULT false;
ALTER TABLE edu_course_offering DROP CONSTRAINT ck_offering_requires_teacher;
ALTER TABLE edu_course_offering ADD CONSTRAINT ck_offering_requires_teacher CHECK (
    (NOT teacher_optional AND (status = 'ENROLLMENT_ONLY' OR teacher_id IS NOT NULL))
    OR (teacher_optional AND teacher_id IS NULL AND co_teacher_id IS NULL AND administrative_class_id IS NOT NULL)
);
ALTER TABLE edu_schedule_entry ALTER COLUMN classroom_id DROP NOT NULL;
ALTER TABLE edu_course_offering DROP CONSTRAINT ck_edu_offering_students;
ALTER TABLE edu_course_offering ADD CONSTRAINT ck_edu_offering_students CHECK (
    student_count > 0 OR ((teacher_optional OR status IN ('TEACHING_RESOURCE_ONLY', 'ENROLLMENT_ONLY')) AND student_count = 0)
);
