package com.chronos.education.clearance;

import com.chronos.education.scheduling.service.EducationDataScopeService;
import com.chronos.Idao.IAdminUserRepository;
import com.chronos.Idao.IEmployeeAssignmentRepository;
import com.chronos.service.iService.IAuditLogService;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class GraduationClearanceService {
	private final JdbcClient db;
	private final EducationDataScopeService scopes;
	private final IAdminUserRepository users;
	private final IEmployeeAssignmentRepository assignments;
	private final IAuditLogService audit;

	public record Page(List<Map<String,Object>> content,long totalElements) {}
	private record Case(String id,String school,String student,String status) {}
	private record Item(String id,String code,String kind,String department,String status) {}
	private record Check(String status,String evidence) {}

	@Transactional(readOnly=true)
	public Page page(String school,String keyword,String status,int page,int size,String actor) {
		var campuses = campuses(school,actor);
		if (campuses.isEmpty()) return new Page(List.of(),0);
		String from = """
				FROM edu_clearance_case c JOIN edu_graduation_audit g ON g.id=c.graduation_audit_id
				JOIN edu_student_profile s ON s.id=c.student_id JOIN edu_administrative_class cl ON cl.id=s.administrative_class_id
				WHERE c.school_id=:school AND cl.campus_id IN (:campuses)
				  AND (:status='' OR c.status=:status)
				  AND (:keyword='' OR strpos(lower(concat_ws(' ',s.student_name,s.student_no)),lower(:keyword))>0)
				""";
		var params = Map.of("school",school,"campuses",campuses,"status",status,"keyword",keyword.strip());
		int limit = Math.clamp(size,1,100);
		var rows = db.sql("""
				SELECT c.id,c.status,c.started_at,c.completed_at,s.student_name,s.student_no,
				       s.enrollment_status,g.status AS qualification_status,
				       (SELECT count(*) FROM edu_clearance_item i WHERE i.case_id=c.id AND i.status='PASSED') passed_items,
				       (SELECT count(*) FROM edu_clearance_item i WHERE i.case_id=c.id) total_items
				""" + from + " ORDER BY c.started_at DESC,c.id LIMIT :limit OFFSET :offset").params(params)
				.param("limit",limit).param("offset",(long)Math.max(page,0)*limit).query().listOfRows();
		return new Page(rows,db.sql("SELECT count(*) " + from).params(params).query(Long.class).single());
	}

	@Transactional
	public String start(String school,String qualification,String actor) {
		var campuses = campuses(school,actor);
		if (campuses.isEmpty()) throw new AccessDeniedException("无权访问该学校学生");
		String student = db.sql("""
				SELECT s.id FROM edu_graduation_audit g JOIN edu_student_profile s ON s.id=g.student_id
				JOIN edu_administrative_class cl ON cl.id=s.administrative_class_id
				WHERE g.id=:qualification AND g.school_id=:school AND g.status='APPROVED'
				  AND cl.campus_id IN (:campuses) AND s.enrollment_status='GRADUATED'
				  AND EXISTS(SELECT 1 FROM edu_student_status_change sc WHERE sc.student_id=s.id
				        AND sc.to_status='GRADUATED' AND sc.status='APPROVED' AND sc.applied_at IS NOT NULL)
				""").param("qualification",qualification).param("school",school).param("campuses",campuses)
				.query(String.class).optional().orElseThrow(() ->
						new IllegalStateException("须先通过毕业资格审核并完成毕业学籍异动"));
		String id = UUID.randomUUID().toString();
		int inserted = db.sql("""
				INSERT INTO edu_clearance_case(id,school_id,student_id,graduation_audit_id,started_by)
				VALUES(:id,:school,:student,:qualification,:actor) ON CONFLICT(school_id,student_id) DO NOTHING
				""").param("id",id).param("school",school).param("student",student).param("qualification",qualification)
				.param("actor",actor).update();
		if (inserted == 0) return db.sql("SELECT id FROM edu_clearance_case WHERE school_id=:school AND student_id=:student")
				.param("school",school).param("student",student).query(String.class).single();
		var rules = effectiveRules(school);
		if (rules.stream().noneMatch(rule -> Boolean.TRUE.equals(rule.get("active")))) {
			throw new IllegalStateException("请先配置至少一个启用的离校核查项");
		}
		for (var rule : rules) {
			if (!Boolean.TRUE.equals(rule.get("active"))) continue;
			db.sql("""
					INSERT INTO edu_clearance_item(id,case_id,rule_code,label,verify_kind,department_id)
					VALUES(:id,:case,:code,:label,:kind,:department)
					""").param("id",UUID.randomUUID().toString()).param("case",id).param("code",rule.get("code"))
					.param("label",rule.get("label")).param("kind",rule.get("verify_kind"))
					.param("department",rule.get("department_id")).update();
		}
		audit.log(actor,"EDU_GRADUATION_CLEARANCE_START","caseId="+id,school);
		return id;
	}

	@Transactional(readOnly=true)
	public List<Map<String,Object>> rules(String school,String actor) {
		campuses(school,actor);
		return effectiveRules(school);
	}

	@Transactional(readOnly=true)
	public List<Map<String,Object>> departments(String school,String actor) {
		var campuses = campuses(school,actor);
		if (campuses.isEmpty()) return List.of();
		return db.sql("""
				SELECT id,organization_unit_name AS label FROM t_organization_unit
				WHERE org_id IN (:campuses) AND status=1 ORDER BY organization_unit_name,id
				""").param("campuses",campuses).query().listOfRows();
	}

	@Transactional
	public void saveRule(String school,String code,String label,String kind,String department,boolean active,String actor) {
		var campuses = campuses(school,actor);
		if (!code.matches("[A-Z0-9_]{1,32}") || !Set.of("DORM","INTERNSHIP","MANUAL").contains(kind)) {
			throw new IllegalArgumentException("核查编码或类型无效");
		}
		if ("MANUAL".equals(kind) && (department == null || !db.sql("""
				SELECT EXISTS(SELECT 1 FROM t_organization_unit WHERE id=:department AND org_id IN (:campuses) AND status=1)
				""").param("department",department).param("campuses",campuses).query(Boolean.class).single())) {
			throw new IllegalArgumentException("人工核查须指定本校启用的责任部门");
		}
		db.sql("""
				INSERT INTO edu_clearance_rule(id,school_id,code,label,verify_kind,department_id,active)
				VALUES(:id,:school,:code,:label,:kind,:department,:active)
				ON CONFLICT(school_id,code) DO UPDATE SET label=excluded.label,verify_kind=excluded.verify_kind,
				    department_id=excluded.department_id,active=excluded.active
				""").param("id",UUID.randomUUID().toString()).param("school",school).param("code",code)
				.param("label",label.strip()).param("kind",kind).param("department","MANUAL".equals(kind)?department:null)
				.param("active",active).update();
		audit.log(actor,"EDU_GRADUATION_CLEARANCE_RULE","code="+code,school);
	}

	private List<Map<String,Object>> effectiveRules(String school) {
		return db.sql("""
				SELECT code,label,verify_kind,department_id,active FROM edu_clearance_rule WHERE school_id=:school
				UNION ALL
				SELECT defaults.code,defaults.label,defaults.kind,NULL,true
				FROM (VALUES ('DORM','退宿核查','DORM'),('INTERNSHIP','实习结项核查','INTERNSHIP')) defaults(code,label,kind)
				WHERE NOT EXISTS(SELECT 1 FROM edu_clearance_rule r WHERE r.school_id=:school AND r.code=defaults.code)
				ORDER BY code
				""").param("school",school).query().listOfRows();
	}

	@Transactional(readOnly=true)
	public List<Map<String,Object>> items(String id,String actor) {
		checkCase(id,actor,false);
		return db.sql("""
				SELECT i.id,i.rule_code,i.label,i.verify_kind,i.status,i.evidence,i.verified_by,i.verified_at,
				       ou.organization_unit_name AS department
				FROM edu_clearance_item i LEFT JOIN t_organization_unit ou ON ou.id=i.department_id
				WHERE i.case_id=:id ORDER BY i.rule_code
				""").param("id",id).query().listOfRows();
	}

	@Transactional
	public String verify(String id,String itemId,boolean passed,String evidence,String actor) {
		var value = checkCase(id,actor,true);
		requireOpen(value);
		var item = rulesForCase(id).stream().filter(rule -> rule.id().equals(itemId)).findFirst()
				.orElseThrow(() -> new IllegalArgumentException("核查项不属于该离校记录"));
		Check check;
		if ("MANUAL".equals(item.kind())) {
			requireDepartment(item.department(),actor);
			if (evidence == null || evidence.isBlank()) throw new IllegalArgumentException("请填写人工核查依据");
			check = new Check(passed?"PASSED":"BLOCKED",evidence.strip());
		} else {
			check = auto(value,item,actor);
		}
		saveCheck(item,check,actor);
		audit.log(actor,"EDU_GRADUATION_CLEARANCE_VERIFY","caseId="+id+",item="+item.code()+",result="+check.status(),value.school());
		return check.status();
	}

	@Transactional
	public boolean finish(String id,String actor) {
		var value = checkCase(id,actor,true);
		if ("COMPLETE".equals(value.status())) return true;
		boolean complete = true;
		for (var item : rulesForCase(id)) {
			if ("MANUAL".equals(item.kind())) {
				complete &= "PASSED".equals(item.status());
				continue;
			}
			var check = auto(value,item,actor);
			saveCheck(item,check,actor);
			complete &= "PASSED".equals(check.status());
		}
		if (!complete) return false;
		db.sql("UPDATE edu_clearance_case SET status='COMPLETE',completed_by=:actor,completed_at=now() WHERE id=:id")
				.param("id",id).param("actor",actor).update();
		audit.log(actor,"EDU_GRADUATION_CLEARANCE_COMPLETE","caseId="+id,value.school());
		return true;
	}

	private Check auto(Case value,Item item,String actor) {
		var campuses = campuses(value.school(),actor);
		if (!scopes.resolve(actor).fullAccess() && !campuses.contains(value.school())) {
			throw new AccessDeniedException("自动核查与办结需要学校级数据范围");
		}
		boolean open = switch(item.kind()) {
			case "DORM" -> db.sql("""
					SELECT EXISTS(SELECT 1 FROM edu_student_accommodation a JOIN edu_dorm_bed b ON b.id=a.bed_id
					    JOIN edu_dorm_room r ON r.id=b.room_id JOIN edu_dorm_building h ON h.id=r.building_id
					    WHERE a.student_id=:student AND a.status='ACTIVE' AND h.organization_id IN (:campuses))
					""").param("student",value.student()).param("campuses",campuses).query(Boolean.class).single();
			case "INTERNSHIP" -> db.sql("""
					SELECT EXISTS(SELECT 1 FROM edu_internship_placement p
					    WHERE p.school_id=:school AND p.student_id=:student AND p.status IN ('SUBMITTED','APPROVED','ACTIVE'))
					""").param("school",value.school()).param("student",value.student()).query(Boolean.class).single();
			default -> throw new IllegalArgumentException("不支持的自动核查类型");
		};
		String detail = "DORM".equals(item.kind()) ? (open?"仍有在住宿分配，请先退宿":"未发现仍在生效的校内住宿分配")
				: (open?"仍有待办理实习安排，请先完成结项":"未发现待办理的本校实习安排");
		return new Check(open?"BLOCKED":"PASSED",detail);
	}

	private void saveCheck(Item item,Check check,String actor) {
		db.sql("""
				UPDATE edu_clearance_item SET status=:status,evidence=:evidence,verified_by=:actor,verified_at=now()
				WHERE id=:id
				""").param("id",item.id()).param("status",check.status()).param("evidence",check.evidence())
				.param("actor",actor).update();
	}

	private List<Item> rulesForCase(String id) {
		return db.sql("SELECT id,rule_code,verify_kind,department_id,status FROM edu_clearance_item WHERE case_id=:id ORDER BY rule_code")
				.param("id",id).query((rs,n)->new Item(rs.getString(1),rs.getString(2),rs.getString(3),rs.getString(4),rs.getString(5))).list();
	}

	private Case checkCase(String id,String actor,boolean lock) {
		var value = db.sql("""
				SELECT c.id,c.school_id,c.student_id,c.status,cl.campus_id FROM edu_clearance_case c
				JOIN edu_student_profile s ON s.id=c.student_id JOIN edu_administrative_class cl ON cl.id=s.administrative_class_id
				WHERE c.id=:id
				""" + (lock?" FOR UPDATE OF c":"")).param("id",id).query().listOfRows().stream().findFirst()
				.orElseThrow(() -> new IllegalArgumentException("离校记录不存在"));
		String school = (String)value.get("school_id");
		if (!campuses(school,actor).contains(value.get("campus_id"))) throw new AccessDeniedException("无权访问该学生");
		return new Case(id,school,(String)value.get("student_id"),(String)value.get("status"));
	}

	private Set<String> campuses(String school,String actor) {
		if (school == null || school.isBlank()) throw new IllegalArgumentException("请选择学校");
		return scopes.scheduleOrganizationCampuses(scopes.resolve(actor),school);
	}

	private void requireOpen(Case value) {
		if (!"OPEN".equals(value.status())) throw new IllegalStateException("离校记录已办结");
	}

	private void requireDepartment(String department,String actor) {
		if (scopes.resolve(actor).fullAccess()) return;
		var user = users.findByUsername(actor);
		if (user == null || user.getEmployeeId() == null || assignments.findCurrentAssignments(user.getEmployeeId(), LocalDate.now())
				.stream().noneMatch(item -> department != null && department.equals(item.getOrganizationUnitId()))) {
			throw new AccessDeniedException("当前账号不属于该核查项的责任部门");
		}
	}
}
