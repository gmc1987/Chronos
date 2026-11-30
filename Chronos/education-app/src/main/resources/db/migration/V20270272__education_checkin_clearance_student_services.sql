CREATE TABLE edu_admission_checkin (
    candidate_id varchar(64) PRIMARY KEY REFERENCES edu_admission_candidate(id),
    organization_id varchar(64) NOT NULL REFERENCES t_organization(id),
    status varchar(24) NOT NULL DEFAULT 'WAITING',
    invite_hash varchar(64) UNIQUE,
    invite_until timestamp,
    review_note varchar(1000),
    reviewed_by varchar(128),
    completed_at timestamp,
    attempts integer NOT NULL DEFAULT 0,
    updated_at timestamp NOT NULL DEFAULT now(),
    CHECK (status IN ('WAITING','NEEDS_DOCS','SUBMITTED','READY','FAILED','COMPLETE'))
);
CREATE INDEX idx_admission_checkin_scope ON edu_admission_checkin(organization_id,status,updated_at DESC);
CREATE TABLE edu_admission_checkin_document (
    file_id varchar(64) PRIMARY KEY,
    candidate_id varchar(64) NOT NULL REFERENCES edu_admission_checkin(candidate_id),
    filename varchar(255) NOT NULL,
    submitted_at timestamp NOT NULL DEFAULT now()
);
CREATE INDEX idx_admission_checkin_document_candidate ON edu_admission_checkin_document(candidate_id,submitted_at DESC);

CREATE TABLE edu_clearance_rule (
    id varchar(64) PRIMARY KEY,
    school_id varchar(64) NOT NULL REFERENCES t_organization(id),
    code varchar(32) NOT NULL,
    label varchar(120) NOT NULL,
    verify_kind varchar(16) NOT NULL CHECK (verify_kind IN ('DORM','INTERNSHIP','MANUAL')),
    department_id varchar(64) REFERENCES t_organization_unit(id),
    active boolean NOT NULL DEFAULT true,
    UNIQUE(school_id, code)
);
CREATE TABLE edu_clearance_case (
    id varchar(64) PRIMARY KEY,
    school_id varchar(64) NOT NULL REFERENCES t_organization(id),
    student_id varchar(64) NOT NULL REFERENCES edu_student_profile(id),
    graduation_audit_id varchar(64) NOT NULL REFERENCES edu_graduation_audit(id),
    status varchar(16) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN','COMPLETE')),
    started_by varchar(128) NOT NULL,
    started_at timestamp NOT NULL DEFAULT now(),
    completed_by varchar(128), completed_at timestamp,
    UNIQUE(school_id, student_id)
);
CREATE INDEX idx_clearance_case_scope ON edu_clearance_case(school_id,status,started_at DESC);
CREATE TABLE edu_clearance_item (
    id varchar(64) PRIMARY KEY,
    case_id varchar(64) NOT NULL REFERENCES edu_clearance_case(id),
    rule_code varchar(32) NOT NULL, label varchar(120) NOT NULL,
    verify_kind varchar(16) NOT NULL,
    department_id varchar(64) REFERENCES t_organization_unit(id),
    status varchar(16) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','PASSED','BLOCKED')),
    evidence varchar(1000), verified_by varchar(128), verified_at timestamp,
    UNIQUE(case_id, rule_code)
);

CREATE TABLE edu_student_service_record (
    id varchar(64) PRIMARY KEY,
    school_id varchar(64) NOT NULL REFERENCES t_organization(id),
    kind varchar(16) NOT NULL CHECK (kind IN ('CERTIFICATE','TEXTBOOK','DESTINATION')),
    term_id varchar(64) NOT NULL REFERENCES edu_academic_term(id),
    student_id varchar(64) REFERENCES edu_student_profile(id),
    class_id varchar(64) REFERENCES edu_administrative_class(id),
    course_id varchar(64) REFERENCES edu_course_catalog(id),
    employer_id varchar(64) REFERENCES edu_internship_company(id),
    title varchar(150) NOT NULL,
    destination_type varchar(24),
    quantity integer CHECK (quantity > 0),
    issued_quantity integer CHECK (issued_quantity > 0 AND issued_quantity <= quantity),
    certificate_no varchar(80),
    status varchar(16) NOT NULL CHECK (status IN ('SUBMITTED','APPROVED','REJECTED','ISSUED')),
    created_by varchar(128) NOT NULL, created_at timestamp NOT NULL DEFAULT now(),
    reviewed_by varchar(128), reviewed_at timestamp, review_note varchar(1000),
    issued_by varchar(128), issued_at timestamp,
    CHECK ((kind = 'TEXTBOOK' AND student_id IS NULL AND class_id IS NOT NULL AND course_id IS NOT NULL AND quantity IS NOT NULL)
       OR (kind IN ('CERTIFICATE','DESTINATION') AND student_id IS NOT NULL AND class_id IS NULL AND course_id IS NULL)),
    CHECK ((kind = 'DESTINATION') = (destination_type IS NOT NULL))
);
CREATE INDEX idx_student_service_scope ON edu_student_service_record(school_id,kind,term_id,status,created_at DESC);
CREATE UNIQUE INDEX uq_student_service_certificate ON edu_student_service_record(school_id,term_id,student_id,lower(title))
    WHERE kind='CERTIFICATE' AND status <> 'REJECTED';
CREATE UNIQUE INDEX uq_student_service_textbook ON edu_student_service_record(school_id,term_id,class_id,course_id)
    WHERE kind='TEXTBOOK' AND status <> 'REJECTED';
CREATE UNIQUE INDEX uq_student_service_destination ON edu_student_service_record(school_id,term_id,student_id)
    WHERE kind='DESTINATION' AND status <> 'REJECTED';
CREATE UNIQUE INDEX uq_student_service_certificate_no ON edu_student_service_record(school_id,lower(title),certificate_no)
    WHERE certificate_no IS NOT NULL;

INSERT INTO t_menu(id,menu_name,path,parent_id,order_num,create_by,create_time)
SELECT 'education-student-services-menu','学生发展服务','/admin/education/student-services',parent_id,23,'SYSTEM',now()
FROM t_menu WHERE path='/admin/education/graduation-audits' ORDER BY id LIMIT 1
ON CONFLICT(id) DO NOTHING;

INSERT INTO t_permission(id,permission_code,permission_name,permission_type,action_type,menu_id,built_in,status,create_by,create_time)
SELECT md5(code),code,label,'MENU_ACTION',action, 'education-student-services-menu',true,1,'SYSTEM',now()
FROM (VALUES ('education:student-services:view','查看学生发展服务','VIEW'),
             ('education:student-services:manage','登记学生发展服务及发放','MANAGE'),
             ('education:student-services:review','复核学生发展服务','REVIEW')) permissions(code,label,action)
ON CONFLICT(permission_code) DO NOTHING;

INSERT INTO t_role_permission(role_id,permission_id)
SELECT r.id,p.id FROM t_role r CROSS JOIN t_permission p
WHERE (r.role_code='EDU_ADMIN' AND p.permission_code IN ('education:student-services:view','education:student-services:manage'))
   OR (r.role_code='EDU_ACADEMIC_APPROVER' AND p.permission_code IN ('education:student-services:view','education:student-services:review'))
ON CONFLICT DO NOTHING;

INSERT INTO t_role_menu(role_id,menu_id)
SELECT id,'education-student-services-menu' FROM t_role WHERE role_code IN ('EDU_ADMIN','EDU_ACADEMIC_APPROVER')
ON CONFLICT DO NOTHING;
