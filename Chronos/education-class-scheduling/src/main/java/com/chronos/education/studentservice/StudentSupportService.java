package com.chronos.education.studentservice;

import com.chronos.education.scheduling.service.EducationDataScopeService;
import com.chronos.service.iService.IAuditLogService;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class StudentSupportService {
	private static final Set<String> KINDS = Set.of("CERTIFICATE","TEXTBOOK","DESTINATION");
	private static final Set<String> DESTINATIONS = Set.of("EMPLOYMENT","FURTHER_STUDY","ENTREPRENEURSHIP","SEEKING","OTHER");
	private static final String RECORDS = """
			FROM edu_student_service_record r LEFT JOIN edu_student_profile s ON s.id=r.student_id
			JOIN edu_administrative_class cl ON cl.id=coalesce(r.class_id,s.administrative_class_id)
			JOIN edu_academic_term t ON t.id=r.term_id
			LEFT JOIN edu_course_catalog course ON course.id=r.course_id
			LEFT JOIN edu_internship_company employer ON employer.id=r.employer_id AND employer.school_id=r.school_id
			WHERE r.school_id=:school AND cl.campus_id IN (:campuses) AND r.kind=:kind
			  AND (:term='' OR r.term_id=:term) AND (:status='' OR r.status=:status)
			  AND (:keyword='' OR strpos(lower(concat_ws(' ',r.title,s.student_name,s.student_no,cl.class_name,
			         course.course_name,employer.company_name,r.certificate_no)),lower(:keyword))>0)
			""";
	private final JdbcClient db;
	private final EducationDataScopeService scopes;
	private final IAuditLogService audit;

	public record Page(List<Map<String,Object>> content,long totalElements) {}
	public record Command(@NotBlank @Size(max=64) String schoolId,@NotBlank @Size(max=64) String termId,
			@NotBlank @Size(max=16) String kind,@NotBlank @Size(max=150) String title,@Size(max=64) String studentId,
			@Size(max=64) String classId,@Size(max=64) String courseId,@Size(max=64) String employerId,
			@Size(max=24) String destinationType,Integer quantity) {}

	@Transactional(readOnly=true)
	public Page page(String school,String kind,String term,String status,String keyword,int page,int size,String actor) {
		var campuses = campuses(school,actor);
		requireKind(kind);
		if (!term.isBlank()) requireTerm(school,term);
		if (campuses.isEmpty()) return new Page(List.of(),0);
		int limit = Math.clamp(size,1,100);
		var params = Map.of("school",school,"campuses",campuses,"kind",kind,"term",term,"status",status,"keyword",keyword.strip());
		var rows = db.sql("""
				SELECT r.id,r.kind,r.term_id,r.title,r.status,r.destination_type,r.quantity,r.issued_quantity,r.certificate_no,
				       r.review_note,r.created_at,r.reviewed_at,t.term_name,s.student_name,s.student_no,cl.class_name,
				       course.course_name,employer.company_name AS employer_name
				""" + RECORDS + " ORDER BY r.created_at DESC,r.id LIMIT :limit OFFSET :offset").params(params)
				.param("limit",limit).param("offset",(long)Math.max(0,page)*limit).query().listOfRows();
		return new Page(rows,db.sql("SELECT count(*) " + RECORDS).params(params).query(Long.class).single());
	}

	@Transactional
	public String submit(Command command,String actor) {
		var campuses = campuses(command.schoolId(),actor);
		if (campuses.isEmpty()) throw new AccessDeniedException("无权操作该学校");
		requireKind(command.kind());
		requireTerm(command.schoolId(),command.termId());
		boolean textbook = "TEXTBOOK".equals(command.kind());
		boolean destination = "DESTINATION".equals(command.kind());
		if (textbook) {
			if (command.quantity() == null || command.quantity() <= 0 || command.quantity() > 100000) {
				throw new IllegalArgumentException("教材需求数量须在 1 至 100000 之间");
			}
			if (!db.sql("""
					SELECT EXISTS(SELECT 1 FROM edu_term_course_plan p
					    JOIN edu_administrative_class cl ON cl.id=p.administrative_class_id
					    JOIN edu_course_catalog course ON course.id=p.course_id
					    WHERE p.academic_term_id=:term AND cl.id=:class AND course.id=:course
					      AND cl.campus_id IN (:campuses) AND cl.status='ACTIVE' AND course.enabled)
					""").param("term",command.termId()).param("class",command.classId()).param("course",command.courseId())
					.param("campuses",campuses).query(Boolean.class).single()) {
				throw new IllegalArgumentException("请选择本校该学期开课计划中的班级和课程");
			}
		} else {
			boolean eligible = db.sql("""
					SELECT EXISTS(SELECT 1 FROM edu_student_profile s
					    JOIN edu_administrative_class cl ON cl.id=s.administrative_class_id
					    WHERE s.id=:student AND cl.campus_id IN (:campuses) AND s.enrollment_status=:status)
					""").param("student",command.studentId()).param("campuses",campuses)
					.param("status",destination?"GRADUATED":"ACTIVE").query(Boolean.class).single();
			if (!eligible) throw new IllegalArgumentException(destination?"请选择本校已毕业学生":"请选择本校在籍学生");
		}
		if (destination && (command.destinationType() == null || !DESTINATIONS.contains(command.destinationType()))) {
			throw new IllegalArgumentException("请选择毕业去向类型");
		}
		String employer = null;
		if (destination && command.employerId() != null && !command.employerId().isBlank()) {
			if (!"EMPLOYMENT".equals(command.destinationType()) || !db.sql("""
					SELECT EXISTS(SELECT 1 FROM edu_internship_company WHERE id=:id AND school_id=:school AND status='APPROVED')
					""").param("id",command.employerId()).param("school",command.schoolId()).query(Boolean.class).single()) {
				throw new IllegalArgumentException("就业去向只能引用本校已审核通过的实习企业");
			}
			employer = command.employerId();
		}
		String id = UUID.randomUUID().toString();
		try {
			db.sql("""
					INSERT INTO edu_student_service_record(id,school_id,term_id,kind,title,student_id,class_id,course_id,
					    employer_id,destination_type,quantity,status,created_by)
					VALUES(:id,:school,:term,:kind,:title,:student,:class,:course,:employer,:destination,:quantity,'SUBMITTED',:actor)
					""").param("id",id).param("school",command.schoolId()).param("term",command.termId())
					.param("kind",command.kind()).param("title",command.title().strip())
					.param("student",textbook?null:command.studentId()).param("class",textbook?command.classId():null)
					.param("course",textbook?command.courseId():null).param("employer",employer)
					.param("destination",destination?command.destinationType():null).param("quantity",textbook?command.quantity():null)
					.param("actor",actor).update();
		} catch (DuplicateKeyException exception) {
			throw new IllegalStateException("当前学期已有同一业务对象的生效记录",exception);
		}
		audit.log(actor,"EDU_STUDENT_SERVICE_SUBMIT","kind="+command.kind()+",recordId="+id,command.schoolId());
		return id;
	}

	@Transactional
	public void review(String id,boolean approved,String note,String actor) {
		var row = lock(id,actor);
		if (!"SUBMITTED".equals(row.get("status"))) throw new IllegalStateException("当前记录不可复核");
		if (actor.equals(row.get("created_by"))) throw new AccessDeniedException("登记人不能复核自己的记录");
		if (!approved && (note == null || note.isBlank())) throw new IllegalArgumentException("请填写驳回原因");
		db.sql("""
				UPDATE edu_student_service_record SET status=:status,review_note=:note,reviewed_by=:actor,reviewed_at=now()
				WHERE id=:id
				""").param("status",approved?"APPROVED":"REJECTED").param("note",note).param("actor",actor).param("id",id).update();
		audit.log(actor,"EDU_STUDENT_SERVICE_REVIEW","recordId="+id+",approved="+approved,(String)row.get("school_id"));
	}

	@Transactional
	public void issue(String id,String certificateNo,Integer quantity,String actor) {
		var row = lock(id,actor);
		if (!"APPROVED".equals(row.get("status")) || "DESTINATION".equals(row.get("kind"))) {
			throw new IllegalStateException("当前记录不可登记发放");
		}
		boolean certificate = "CERTIFICATE".equals(row.get("kind"));
		if (certificate && (certificateNo == null || certificateNo.isBlank())) throw new IllegalArgumentException("请填写证书编号");
		Integer cumulative = null;
		String status = "ISSUED";
		if (!certificate) {
			int requested = ((Number)row.get("quantity")).intValue();
			int delivered = row.get("issued_quantity") instanceof Number count ? count.intValue() : 0;
			if (quantity == null || quantity <= 0 || quantity > requested - delivered) {
				throw new IllegalArgumentException("本次发放数量不能超过剩余未发放需求");
			}
			cumulative = delivered + quantity;
			if (cumulative < requested) status = "APPROVED";
		}
		try {
			db.sql("""
					UPDATE edu_student_service_record SET status=:status,certificate_no=:no,issued_quantity=:quantity,
					    issued_by=:actor,issued_at=now() WHERE id=:id
					""").param("status",status).param("no",certificate?certificateNo.strip():null).param("quantity",cumulative)
					.param("actor",actor).param("id",id).update();
		} catch (DuplicateKeyException exception) {
			throw new IllegalStateException("该证书编号已登记",exception);
		}
		audit.log(actor,"EDU_STUDENT_SERVICE_ISSUE","recordId="+id+",issuedQuantity="+quantity,(String)row.get("school_id"));
	}

	@Transactional(readOnly=true)
	public List<Map<String,Object>> destinations(String school,String term,String actor) {
		var campuses = campuses(school,actor);
		requireTerm(school,term);
		if (campuses.isEmpty()) return List.of();
		return db.sql("""
				SELECT r.destination_type,count(*) AS total
				FROM edu_student_service_record r JOIN edu_student_profile s ON s.id=r.student_id
				JOIN edu_administrative_class cl ON cl.id=s.administrative_class_id
				WHERE r.school_id=:school AND r.term_id=:term AND r.kind='DESTINATION'
				  AND r.status='APPROVED' AND cl.campus_id IN (:campuses)
				GROUP BY r.destination_type ORDER BY r.destination_type
				""").param("school",school).param("term",term).param("campuses",campuses).query().listOfRows();
	}

	@Transactional(readOnly=true)
	public Page options(String school,String type,String term,String classId,String keyword,int page,int size,String actor) {
		var campuses = campuses(school,actor);
		if (campuses.isEmpty()) return new Page(List.of(),0);
		if (!term.isBlank()) requireTerm(school,term);
		String choice = switch(type) {
			case "term" -> "SELECT id,concat_ws(' · ',term_name,local_term_code) label FROM edu_academic_term WHERE organization_id=:school";
			case "student","graduate" -> """
					SELECT s.id,concat_ws(' · ',s.student_name,s.student_no) label FROM edu_student_profile s
					JOIN edu_administrative_class cl ON cl.id=s.administrative_class_id
					WHERE cl.campus_id IN (:campuses) AND s.enrollment_status=:studentStatus
					""";
			case "class" -> """
					SELECT DISTINCT cl.id,cl.class_name label FROM edu_administrative_class cl
					JOIN edu_term_course_plan p ON p.administrative_class_id=cl.id
					WHERE cl.campus_id IN (:campuses) AND cl.status='ACTIVE' AND p.academic_term_id=:term
					""";
			case "course" -> """
					SELECT DISTINCT c.id,concat_ws(' · ',c.course_name,c.course_code) label FROM edu_course_catalog c
					JOIN edu_term_course_plan p ON p.course_id=c.id JOIN edu_administrative_class cl ON cl.id=p.administrative_class_id
					WHERE cl.campus_id IN (:campuses) AND cl.id=:class AND p.academic_term_id=:term AND c.enabled
					""";
			case "employer" -> "SELECT id,company_name label FROM edu_internship_company WHERE school_id=:school AND status='APPROVED'";
			default -> throw new IllegalArgumentException("不支持的选项类型");
		};
		int limit = Math.clamp(size,1,100);
		var params = new LinkedHashMap<String,Object>();
		params.put("school",school); params.put("campuses",campuses); params.put("term",term);
		params.put("class",classId); params.put("keyword",keyword.strip());
		params.put("studentStatus","graduate".equals(type)?"GRADUATED":"ACTIVE");
		String from = " FROM ("+choice+") option WHERE (:keyword='' OR strpos(lower(label),lower(:keyword))>0)";
		var rows = db.sql("SELECT id,label"+from+" ORDER BY label,id LIMIT :limit OFFSET :offset").params(params)
				.param("limit",limit).param("offset",(long)Math.max(page,0)*limit).query().listOfRows();
		return new Page(rows,db.sql("SELECT count(*)"+from).params(params).query(Long.class).single());
	}

	private Map<String,Object> lock(String id,String actor) {
		var row = db.sql("""
				SELECT r.*,cl.campus_id FROM edu_student_service_record r
				LEFT JOIN edu_student_profile s ON s.id=r.student_id
				JOIN edu_administrative_class cl ON cl.id=coalesce(r.class_id,s.administrative_class_id)
				WHERE r.id=:id FOR UPDATE OF r
				""").param("id",id).query().listOfRows().stream().findFirst().orElseThrow(() -> new IllegalArgumentException("学生发展记录不存在"));
		if (!campuses((String)row.get("school_id"),actor).contains(row.get("campus_id"))) {
			throw new AccessDeniedException("无权操作该班级或学生");
		}
		return row;
	}

	private Set<String> campuses(String school,String actor) {
		if (school == null || school.isBlank()) throw new IllegalArgumentException("请选择学校");
		return scopes.scheduleOrganizationCampuses(scopes.resolve(actor),school);
	}

	private void requireTerm(String school,String term) {
		if (!db.sql("SELECT EXISTS(SELECT 1 FROM edu_academic_term WHERE id=:term AND organization_id=:school)")
				.param("term",term).param("school",school).query(Boolean.class).single()) {
			throw new AccessDeniedException("学期不属于所选学校");
		}
	}

	private void requireKind(String kind) {
		if (!KINDS.contains(kind)) throw new IllegalArgumentException("不支持的学生发展业务");
	}
}
