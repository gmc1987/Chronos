-- Local ChronosEducation only. psql -f previews and rolls back by default.
-- Pass -v apply=1 after backing up the IAM tables to commit.
\set ON_ERROR_STOP on
\if :{?apply}
\else
\set apply 0
\endif
BEGIN;
DO $$
BEGIN
    IF current_database() <> 'ChronosEducation' THEN
        RAISE EXCEPTION 'This baseline targets the local ChronosEducation database';
    END IF;
END $$;

CREATE TEMP TABLE rbac_role (code text PRIMARY KEY, name text, purpose text, packs text[]) ON COMMIT DROP;
INSERT INTO rbac_role VALUES
 ('ACCEPT_AGENT_1107_SINGLE', '运营单轮验收角色', '本地历史验收账号，仅保留门户公告读取', '{notice}'),
 ('EDU_ADMIN', '教务业务管理员', '维护本机构教务基础数据、开课排课、招生学籍与教师业务发起', '{education_admin,start}'),
 ('EDU_ACADEMIC_APPROVER', '教务审批人', '按数据范围审批培养方案、学籍、教学、成绩及实习业务', '{academic_review,review}'),
 ('EDU_CLASS_ADVISOR', '班主任', '管理所负责班级的作业与家校沟通，处理获分派的学生请假', '{notice,advisor,review}'),
 ('EDU_DEPARTMENT_APPROVER', '系部审批人', '办理分派给系部的审批任务', '{review}'),
 ('EDU_EXAM_APPROVER', '跨校考务审核员', '审核明确授权学校的考试占课及已发布考试变更', '{exam_review}'),
 ('EDU_GRADE_PUBLISHER', '成绩发布人', '发布通过复核的成绩和已获批准的更正', '{grade_read,grade_publish}'),
 ('EDU_GRADE_REVIEWER', '成绩教研审核人', '复核已提交成绩及更正', '{grade_read,grade_review,review}'),
 ('EDU_OPERATION_AGENT_REVIEWER', '学期运营智能体审核员', '查看和审核所分派的智能体审批事项', '{agent_review}'),
 ('EDU_PARENT', '家长', '在绑定学生关系范围内访问家校门户和发起学生请假', '{notice,start,parent}'),
 ('EDU_SCHEDULING_REVIEWER', '走班排课方案审核员', '查看与审核授权学校的候选排课方案', '{schedule_review}'),
 ('EDU_STUDENT', '学生', '访问本人门户信息并发起学生请假', '{notice,start}'),
 ('EDU_SUPERVISION_MANAGER', '教学督导管理员', '创建和分派本机构督导任务并跟踪整改', '{supervision_manage}'),
 ('EDU_SUPERVISOR', '教学督导员', '接受并完成获分派的督导任务', '{supervision_work}'),
 ('EDU_TEACHER', '授课教师', '管理本人教学资料、班级作业及成绩录入与送审', '{notice,start,teacher,homework,grade_read}'),
 ('EDU_TEACHER_PERSONNEL_REVIEWER', '教师人事审核员', '按机构及待办分派审核教师人事业务', '{personnel_review,review}'),
 ('FACILITY_ASSET_MANAGER', '资产管理员', '维护资产台账并发起资产出入库、调拨、报废、维保与盘点业务', '{asset_work}'),
 ('FACILITY_ASSET_REVIEWER', '资产审核员', '在授权机构独立审核资产申请和盘点结果', '{asset_read,asset_review,review}'),
 ('FACILITY_MANAGER', '后勤维修管理员', '管理维修派单、维修人员、物料及维修台账', '{repair_manage}'),
 ('FACILITY_SAFETY_REVIEWER', '后勤安全复核员', '查看资产并复核后勤安全事件', '{asset_read,safety_review}'),
 ('FACILITY_TECHNICIAN', '维修人员', '办理本人维修任务和查询可用物料', '{repair_work}'),
 ('FINANCE_APPROVER', '财务审批人', '办理分派给财务的流程任务', '{review}'),
 ('HOME_SCHOOL_GUARDIAN_REVIEWER', '家长关系审核员', '核验受理范围内的监护关系', '{guardian_review}'),
 ('HR_APPROVER', 'HR审批人', '办理分派给人事的通用流程任务', '{review}'),
 ('PROCUREMENT_APPROVER', '采购审批人', '办理分派给采购的流程任务', '{review}'),
 ('ROLE_AUDITOR', '系统审核员', '查看获授权机构的审计记录', '{audit}'),
 ('ROLE_PLATFORM_USER', '平台用户', '平台基础角色，仅授予门户公告读取', '{notice}'),
 ('WORKFLOW_ADMIN', '流程管理员', '维护流程表单和流程定义，按流程管理授权处置实例及异常', '{workflow_admin}'),
 ('WORKFLOW_USER', 'OA流程用户', '发起获授权流程、查看本人流程并办理分派给自己的任务', '{notice,start,review,workflow_user}');

CREATE TEMP TABLE rbac_pack (pack text, pattern text) ON COMMIT DROP;
INSERT INTO rbac_pack VALUES
 ('notice','message:publication:read'),
 ('start','workflow:definition:view|workflow:instance:(start|view|withdraw)|workflow:task:remind'),
 ('review','workflow:instance:view|workflow:task:(approve|claim|reject|return)'),
 ('workflow_user','workflow:delegation:manage|workflow:directory:view|workflow:task:(transfer|add-sign|cc)'),
 ('workflow_admin','workflow:definition:(view|create|update|delete|publish)|workflow:form:manage|workflow:instance:(view|manage|terminate)|workflow:(monitor|directory):view|workflow:incident:(view|manage)'),
 ('parent','education:home-school:grade:view'),
 ('advisor','education:class:view|education:home-school:communication:(view|create)|education:homework:class:view'),
 ('homework','education:homework:class:(view|create|update|delete|manage)|education:homework:analysis:view'),
 ('teacher','education:teaching:(view|plan:(view|create|update|submit)|lesson:(view|create|update|submit)|(preparation|lesson-plan|courseware|material|research):(view|create|update))|education:supervision:rectification:create|education:teacher:workbench:view|education:score:gradebook:(create|update|submit|import)|education:score:change:request|education:score:gradebook:correction:request'),
 ('grade_read','education:score:(gradebook|scheme):view'),
 ('grade_review','education:score:review'),
 ('grade_publish','education:score:gradebook:(publish|correction:publish)'),
 ('academic_review','education:academic-program:(view|review)|education:graduation-audit:(view|approve)|education:admission:(view|review)|education:internship:(view|approve)|education:teaching:(view|review|plan:view|lesson:view)|education:(question-bank|research:result):review|education:term:view|education:term-registration:view|education:course-enrollment:view|education:score:(review|gradebook:view|scheme:view)|education:student-services:(view|review)'),
 ('education_admin','education:(term|grade|major|class|course|subject|teaching-assignment|resource:venue):(view|create|update|delete|import|template|export|manage)|education:(academic-program|term-registration|course-enrollment|graduation-audit|internship|scheduling):(view|manage)|education:term-course-plan:(view|manage|setup)|education:admission:(view|manage|import|register)|education:student:(view|create|update|import|manage)|education:teacher:business:(view|create|update|manage)|education:exam:(plan|room|invigilation):(view|create|update|delete|manage)|education:student-services:(view|manage)'),
 ('schedule_review','education:scheduling:(view|review)|education:term:view'),
 ('exam_review','education:exam:(change|suspension):approve|education:exam:plan:view|education:(term|subject|resource:venue):view'),
 ('agent_review','education:operation-agent:(view|review)'),
 ('supervision_manage','education:supervision:(plan:(view|create|update|publish)|assignment:(view|create)|record:view|issue:create|review:create)'),
 ('supervision_work','education:supervision:(assignment:(view|accept|check-in|update)|record:(view|create))'),
 ('personnel_review','education:teacher:business:(view|review)'),
 ('asset_read','facility:asset:view'),
 ('asset_work','facility:asset:(view|manage)'),
 ('asset_review','facility:asset-lifecycle:review'),
 ('safety_review','facility:safety:manage'),
 ('repair_manage','facility:(repair:(view|manage|dispatch|work)|(material|material-request|technician):(view|manage)|ledger:view)'),
 ('repair_work','facility:(repair:work|material:view)'),
 ('guardian_review','education:home-school:(guardian:review|parent:view)|education:student:view'),
 ('audit','iam:audit:view');

INSERT INTO t_role (id,role_code,role_name,description,built_in,status,create_by,create_time)
SELECT md5(code),code,name,purpose,true,1,'RBAC_BASELINE',now()
FROM rbac_role WHERE code IN ('EDU_ADMIN','FACILITY_ASSET_MANAGER')
ON CONFLICT (role_code) DO NOTHING;

CREATE TEMP TABLE rbac_permission ON COMMIT DROP AS
SELECT DISTINCT r.id AS role_id,p.id AS permission_id,p.permission_code
FROM rbac_role rule
JOIN t_role r ON r.role_code=rule.code
JOIN rbac_pack pack ON pack.pack=ANY(rule.packs)
JOIN t_permission p ON p.status=1 AND p.permission_code ~ ('^(' || pack.pattern || ')$');

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM rbac_role rule LEFT JOIN t_role r ON r.role_code=rule.code
        WHERE NOT EXISTS (SELECT 1 FROM rbac_permission p WHERE p.role_id=r.id)) THEN
        RAISE EXCEPTION 'A listed role has no matching enabled permission';
    END IF;
    IF EXISTS (SELECT 1 FROM t_role r WHERE r.status=1 AND r.role_code IS DISTINCT FROM 'SUPER_ADMIN'
        AND NOT EXISTS (SELECT 1 FROM rbac_role rule WHERE rule.code=r.role_code)) THEN
        RAISE EXCEPTION 'An enabled role is missing from the reviewed baseline';
    END IF;
END $$;

-- Administrative roles get their own function menus and their parent groups.
-- Portal roles receive portal entries only. API lookups do not imply an admin menu.
CREATE TEMP TABLE rbac_menu (role_id varchar(64), menu_id varchar(64), PRIMARY KEY (role_id,menu_id)) ON COMMIT DROP;
INSERT INTO rbac_menu
WITH RECURSIVE leaves AS (
    SELECT r.id role_id,m.id menu_id,m.parent_id FROM rbac_role rule
    JOIN t_role r ON r.role_code=rule.code CROSS JOIN t_menu m
    WHERE CASE rule.code
      WHEN 'EDU_ADMIN' THEN m.path ~ '^/admin/education/(academic-lifecycle|term-course-plans|teaching-assignments|terms|grades|majors|subjects|classes|courses|classroom-management|scheduling|admissions|students|term-registrations|course-enrollments|graduation-audits|student-services|internships|teacher-personnel|exam/(plans|rooms|invigilation))$'
      WHEN 'EDU_ACADEMIC_APPROVER' THEN m.path ~ '^/admin/education/(academic-lifecycle|admissions|graduation-audits|student-services|internships|teaching-hours|score-center)$'
      WHEN 'EDU_EXAM_APPROVER' THEN m.path='/admin/education/exam/plans'
      WHEN 'EDU_SCHEDULING_REVIEWER' THEN m.path='/admin/education/scheduling'
      WHEN 'EDU_GRADE_REVIEWER' THEN m.path='/admin/education/score-center'
      WHEN 'EDU_GRADE_PUBLISHER' THEN m.path='/admin/education/score-center'
      WHEN 'EDU_CLASS_ADVISOR' THEN m.path='/admin/education/home-school/communications'
      WHEN 'EDU_SUPERVISION_MANAGER' THEN m.path='/admin/education/supervision'
      WHEN 'EDU_SUPERVISOR' THEN m.path='/portal/education/supervision'
      WHEN 'EDU_TEACHER' THEN m.path='/portal/education/supervision/teaching'
      WHEN 'EDU_TEACHER_PERSONNEL_REVIEWER' THEN m.path='/admin/education/teacher-personnel'
      WHEN 'FACILITY_ASSET_MANAGER' THEN m.path ~ '^/admin/assets/(registry|requests|maintenance|inventory|statistics|stocktakes|stocktake-differences)$'
      WHEN 'FACILITY_ASSET_REVIEWER' THEN m.path ~ '^/admin/assets/(registry|requests|statistics|stocktakes|stocktake-differences)$'
      WHEN 'FACILITY_SAFETY_REVIEWER' THEN m.path='/admin/assets/incidents'
      WHEN 'FACILITY_MANAGER' THEN m.path ~ '^/admin/facility/(repairs|ledger|technicians|materials|material-requests)$'
      WHEN 'HOME_SCHOOL_GUARDIAN_REVIEWER' THEN m.path='/admin/education/parents'
      WHEN 'ROLE_AUDITOR' THEN m.path='/admin/audit-logs'
      WHEN 'WORKFLOW_ADMIN' THEN m.path IN ('/admin/workflows','/admin/workflow/forms')
      ELSE false
    END
), tree AS (
    SELECT * FROM leaves
    UNION
    SELECT tree.role_id,m.id,m.parent_id FROM tree JOIN t_menu m ON m.id=tree.parent_id
)
SELECT DISTINCT role_id,menu_id FROM tree;

-- Keep the same action in one grant table. The UI reads direct grants and uses the permission's own menu.
CREATE TEMP TABLE rbac_changed (role_id varchar(64) PRIMARY KEY) ON COMMIT DROP;
CREATE TEMP TABLE rbac_verified_review_scope ON COMMIT DROP AS
SELECT r.id role_id,o.id organization_id
FROM t_role r CROSS JOIN t_organization o
WHERE r.role_code IN ('EDU_SCHEDULING_REVIEWER','EDU_EXAM_APPROVER','EDU_OPERATION_AGENT_REVIEWER')
  AND o.org_code='SCALE-HV-2026' AND o.status=1
  -- Existing local review accounts all explicitly belong to this school.
  AND EXISTS (SELECT 1 FROM t_user_role rel JOIN t_admin_user u ON u.id=rel.user_id
              WHERE rel.role_id=r.id AND u.status=1 AND u.organization_id=o.id)
  AND NOT EXISTS (SELECT 1 FROM t_user_role rel JOIN t_admin_user u ON u.id=rel.user_id
                  WHERE rel.role_id=r.id AND u.status=1 AND u.organization_id IS DISTINCT FROM o.id)
  AND NOT EXISTS (SELECT 1 FROM t_role_data_scope s WHERE s.role_id=r.id
                  AND s.scope_type IN ('ORGANIZATION','CUSTOM_ORGANIZATION') AND s.organization_id=o.id);

INSERT INTO rbac_changed
SELECT r.id FROM t_role r JOIN rbac_role rule ON rule.code=r.role_code
WHERE EXISTS (SELECT 1 FROM t_role_menu_permission x WHERE x.role_id=r.id)
   OR EXISTS ((SELECT permission_id FROM t_role_permission WHERE role_id=r.id)
              EXCEPT (SELECT permission_id FROM rbac_permission WHERE role_id=r.id))
   OR EXISTS ((SELECT permission_id FROM rbac_permission WHERE role_id=r.id)
              EXCEPT (SELECT permission_id FROM t_role_permission WHERE role_id=r.id))
   OR EXISTS ((SELECT menu_id FROM t_role_menu WHERE role_id=r.id)
              EXCEPT (SELECT menu_id FROM rbac_menu WHERE role_id=r.id))
   OR EXISTS ((SELECT menu_id FROM rbac_menu WHERE role_id=r.id)
              EXCEPT (SELECT menu_id FROM t_role_menu WHERE role_id=r.id))
   OR EXISTS (SELECT 1 FROM t_role_data_scope s WHERE s.role_id=r.id
              AND (s.scope_type='ALL' OR (s.scope_type='ORGANIZATION' AND s.organization_id IS NOT NULL)))
   OR EXISTS (SELECT 1 FROM rbac_verified_review_scope s WHERE s.role_id=r.id);

-- Do not change account-role assignments, specific organization grants, or in-flight task ownership.
DELETE FROM t_role_menu_permission g USING rbac_changed r WHERE g.role_id=r.role_id;
DELETE FROM t_role_permission g USING rbac_changed r WHERE g.role_id=r.role_id;
INSERT INTO t_role_permission (role_id,permission_id)
SELECT p.role_id,p.permission_id FROM rbac_permission p JOIN rbac_changed r USING (role_id);
DELETE FROM t_role_menu g USING rbac_changed r WHERE g.role_id=r.role_id;
INSERT INTO t_role_menu (role_id,menu_id)
SELECT m.role_id,m.menu_id FROM rbac_menu m JOIN rbac_changed r USING (role_id);
DELETE FROM t_role_data_scope s USING rbac_changed r WHERE s.role_id=r.role_id AND s.scope_type='ALL';
UPDATE t_role_data_scope s SET scope_type='CUSTOM_ORGANIZATION',last_update_by='RBAC_BASELINE',last_update_time=now()
FROM rbac_changed r WHERE s.role_id=r.role_id AND s.scope_type='ORGANIZATION' AND s.organization_id IS NOT NULL;
INSERT INTO t_role_data_scope (id,role_id,scope_type,organization_id,create_by,create_time)
SELECT md5(role_id || ':ORGANIZATION:' || organization_id),role_id,'CUSTOM_ORGANIZATION',organization_id,'RBAC_BASELINE',now()
FROM rbac_verified_review_scope;

UPDATE t_role r SET role_name=rule.name,description=rule.purpose,last_update_by='RBAC_BASELINE',last_update_time=now()
FROM rbac_role rule WHERE r.role_code=rule.code
AND (r.role_name,r.description) IS DISTINCT FROM (rule.name,rule.purpose);

-- External callers need explicit process ACL even if a seeded definition has ALL as its fallback.
-- Asset flows still enter through the business service's own permissions and organization checks.
WITH starter(flow_pattern,role_codes) AS (
    VALUES
      ('^ACCEPT_AGENT_WF_1108$', ARRAY['SUPER_ADMIN']),
      ('^EDU_(COURSE_ADJUSTMENT_APPROVAL|TEACHING_CONTENT_REVIEW)$', ARRAY['SUPER_ADMIN','EDU_ADMIN','EDU_TEACHER']),
      ('^FACILITY_ASSET_(ACQUIRE|FINAL|ISSUE|RETIRE|TRANSFER)$', ARRAY['SUPER_ADMIN','FACILITY_ASSET_MANAGER']),
      ('^FACILITY_STOCKTAKE$', ARRAY['SUPER_ADMIN','FACILITY_ASSET_MANAGER','FACILITY_ASSET_REVIEWER'])
)
INSERT INTO wf_definition_acl (id,definition_id,subject_type,subject_id,action,enabled,create_by,create_time)
SELECT md5(d.id || ':RBAC_BASELINE:START:' || r.code),d.id,'ROLE',r.code,'START',true,'RBAC_BASELINE',now()
FROM starter s JOIN wf_definition d ON d.flow_code ~ s.flow_pattern AND d.status='PUBLISHED'
CROSS JOIN LATERAL unnest(s.role_codes) AS r(code)
ON CONFLICT (definition_id,subject_type,subject_id,action) DO NOTHING;

-- Invalidate sessions only for users whose effective role grant assignments changed.
UPDATE t_admin_user u SET token_version=coalesce(u.token_version,0)+1
WHERE EXISTS (SELECT 1 FROM t_user_role relation JOIN rbac_changed c USING (role_id) WHERE relation.user_id=u.id);
UPDATE t_refresh_token token SET revoked=true,last_update_by='RBAC_BASELINE',last_update_time=now()
WHERE NOT token.revoked AND EXISTS (
    SELECT 1 FROM t_admin_user u JOIN t_user_role relation ON relation.user_id=u.id
    JOIN rbac_changed c USING (role_id) WHERE u.username=token.username
);

WITH grants AS (
    SELECT role_id,permission_id FROM t_role_permission
    UNION
    SELECT role_id,permission_id FROM t_role_menu_permission
)
SELECT r.role_code,r.role_name,count(p.id) AS effective_permissions,
       (SELECT count(*) FROM t_role_menu m WHERE m.role_id=r.id) AS menu_nodes
FROM t_role r LEFT JOIN grants g ON r.id=g.role_id
LEFT JOIN t_permission p ON p.id=g.permission_id AND p.status=1
WHERE r.status=1 GROUP BY r.id ORDER BY r.role_code;

\if :apply
COMMIT;
\else
ROLLBACK;
\endif
