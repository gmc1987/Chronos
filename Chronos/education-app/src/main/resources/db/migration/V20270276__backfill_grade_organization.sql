-- Historical grades predate organization ownership. Assign an owner only when
-- all resolvable class and teaching references agree on the same organization.
WITH grade_organization_evidence AS (
    SELECT class.grade_id, class.campus_id AS organization_id
    FROM edu_administrative_class class
    WHERE class.grade_id IS NOT NULL
    UNION ALL
    SELECT student.grade_id, class.campus_id
    FROM edu_student_profile student
    JOIN edu_administrative_class class ON class.id = student.administrative_class_id
    WHERE student.grade_id IS NOT NULL
    UNION ALL
    SELECT assignment.grade_id, term.organization_id
    FROM edu_teacher_teaching_assignment assignment
    JOIN edu_academic_term term ON term.id = assignment.academic_term_id
    WHERE assignment.grade_id IS NOT NULL
), unambiguous AS (
    SELECT evidence.grade_id, min(evidence.organization_id) AS organization_id
    FROM grade_organization_evidence evidence
    JOIN t_organization organization ON organization.id = evidence.organization_id
    GROUP BY evidence.grade_id
    HAVING count(DISTINCT evidence.organization_id) = 1
)
UPDATE edu_grade grade
SET organization_id = source.organization_id
FROM unambiguous source
WHERE grade.id = source.grade_id AND grade.organization_id IS NULL;
