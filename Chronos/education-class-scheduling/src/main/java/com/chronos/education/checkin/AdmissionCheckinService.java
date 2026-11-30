package com.chronos.education.checkin;

import com.chronos.education.scheduling.dao.AdmissionCandidateRepository;
import com.chronos.education.scheduling.model.dto.AdmissionDtos.EnrollmentCommand;
import com.chronos.education.scheduling.service.AdmissionService;
import com.chronos.file.service.ManagedFileService;
import com.chronos.security.DirectoryDataScopeGuard;
import com.chronos.service.iService.IAuditLogService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

@Service
@RequiredArgsConstructor
public class AdmissionCheckinService {
	static final String FILE_TYPE = "EDU_ADMISSION_CHECKIN";
	private static final SecureRandom RANDOM = new SecureRandom();
	private final JdbcClient db;
	private final AdmissionService admissions;
	private final AdmissionCandidateRepository candidates;
	private final DirectoryDataScopeGuard scopes;
	private final ManagedFileService files;
	private final IAuditLogService audit;
	private final org.springframework.transaction.PlatformTransactionManager transactions;

	public record ResultPage(List<Map<String, Object>> content, long totalElements) {}
	public record Invitation(String token, LocalDateTime expiresAt) {}
	public record BatchResult(String candidateId, boolean completed, String message) {}

	@Transactional(readOnly = true)
	public ResultPage page(String school, String status, String keyword, int page, int size, Authentication actor) {
		scopes.requireOrganization(actor, school);
		String from = """
				FROM edu_admission_checkin task JOIN edu_admission_candidate c ON c.id=task.candidate_id
				LEFT JOIN edu_student_profile s ON s.id=c.student_id
				LEFT JOIN edu_administrative_class cl ON cl.id=c.planned_class_id
				WHERE task.organization_id=:school AND c.organization_id=:school
				  AND (:status='' OR task.status=:status)
				  AND (:keyword='' OR strpos(lower(concat_ws(' ', c.student_name,c.candidate_no,c.source_batch_no)),lower(:keyword))>0)
				""";
		int limit = Math.clamp(size, 1, 100);
		var filters = Map.of("school", school, "status", status, "keyword", keyword.strip());
		var rows = db.sql("""
				SELECT task.candidate_id,task.status,task.review_note,task.attempts,task.completed_at,
				       c.student_name,c.candidate_no,c.source_batch_no,c.planned_class_id,c.admitted_major_id,c.admission_year,
				       cl.class_name,s.student_no,
				       EXISTS(SELECT 1 FROM edu_student_accommodation a WHERE a.student_id=s.id AND a.status='ACTIVE') AS has_bed
				""" + from + " ORDER BY task.updated_at DESC, task.candidate_id LIMIT :limit OFFSET :offset")
				.params(filters).param("limit", limit).param("offset", (long) Math.max(0, page) * limit).query().listOfRows();
		long total = db.sql("SELECT count(*) " + from).params(filters).query(Long.class).single();
		return new ResultPage(rows, total);
	}

	@Transactional
	public int createBatch(String school, String batch, Authentication actor) {
		scopes.requireOrganization(actor, school);
		int created = db.sql("""
				WITH eligible AS (
				    SELECT id,organization_id FROM edu_admission_candidate
				    WHERE organization_id=:school AND source_batch_no=:batch
				      AND admission_status='VERIFIED' AND student_id IS NULL
				    ORDER BY id FOR UPDATE
				)
				INSERT INTO edu_admission_checkin(candidate_id,organization_id)
				SELECT id,organization_id FROM eligible
				ON CONFLICT(candidate_id) DO NOTHING
				""").param("school", school).param("batch", required(batch,"录取批次")).update();
		audit.log(actor.getName(), "EDU_ADMISSION_CHECKIN_BATCH", "batch=" + batch + ",created=" + created, school);
		return created;
	}

	@Transactional
	public int create(String id, Authentication actor) {
		var candidate = candidates.lockForEnrollment(id).orElseThrow(() -> new IllegalArgumentException("录取记录不存在"));
		scopes.requireOrganization(actor, candidate.getOrganizationId());
		if (!"VERIFIED".equals(candidate.getAdmissionStatus()) || candidate.getStudentId() != null) {
			throw new IllegalStateException("资格复查通过且尚未建档时才能创建报到任务");
		}
		return db.sql("INSERT INTO edu_admission_checkin(candidate_id,organization_id) VALUES(:id,:school) ON CONFLICT DO NOTHING")
				.param("id", id).param("school", candidate.getOrganizationId()).update();
	}

	@Transactional
	public Invitation requestDocuments(String id, String note, Authentication actor) {
		var task = task(id, actor, true);
		requireStatus(task, "WAITING", "NEEDS_DOCS", "SUBMITTED");
		var secret = new byte[32];
		RANDOM.nextBytes(secret);
		String token = Base64.getUrlEncoder().withoutPadding().encodeToString(secret);
		var expiry = LocalDateTime.now().plusDays(3);
		db.sql("""
				UPDATE edu_admission_checkin SET status='NEEDS_DOCS',review_note=:note,invite_hash=:hash,
				    invite_until=:expiry,reviewed_by=:actor,updated_at=now() WHERE candidate_id=:id
				""").param("id", id).param("note", required(note,"补件要求")).param("hash", hash(token))
				.param("expiry", expiry).param("actor", actor.getName()).update();
		audit.log(actor.getName(), "EDU_ADMISSION_REQUEST_DOCUMENTS", "candidateId=" + id, task.school());
		return new Invitation(token, expiry);
	}

	@Transactional(readOnly = true)
	public String instructions(String token) {
		return db.sql("""
				SELECT review_note FROM edu_admission_checkin
				WHERE invite_hash=:hash AND invite_until>now() AND status='NEEDS_DOCS'
				""").param("hash", inviteHash(token)).query(String.class).optional()
				.orElseThrow(() -> new AccessDeniedException("补件链接无效或已过期"));
	}

	@Transactional
	public void submitDocument(String token, MultipartFile file) {
		var task = db.sql("""
				SELECT candidate_id,organization_id,status FROM edu_admission_checkin
				WHERE invite_hash=:hash AND invite_until>now() AND status='NEEDS_DOCS' FOR UPDATE
				""").param("hash", inviteHash(token)).query((rs,n) ->
				new Task(rs.getString(1),rs.getString(2),rs.getString(3))).optional()
				.orElseThrow(() -> new AccessDeniedException("补件链接无效、已使用或已过期"));
		var received = files.uploadRestrictedForBusiness(file, FILE_TYPE, task.id(), "admission:" + task.id());
		db.sql("INSERT INTO edu_admission_checkin_document(file_id,candidate_id,filename) VALUES(:file,:candidate,:name)")
				.param("file", received.id()).param("candidate", task.id()).param("name", received.name()).update();
		db.sql("""
				UPDATE edu_admission_checkin SET status='SUBMITTED',invite_hash=NULL,invite_until=NULL,updated_at=now()
				WHERE candidate_id=:id
				""").param("id", task.id()).update();
		audit.log("admission:" + task.id(), "EDU_ADMISSION_DOCUMENT_SUBMIT", "candidateId=" + task.id(), task.school());
	}

	@Transactional(readOnly = true)
	public List<Map<String,Object>> documents(String id, Authentication actor) {
		task(id, actor, false);
		return db.sql("""
				SELECT file_id,filename,submitted_at FROM edu_admission_checkin_document
				WHERE candidate_id=:id ORDER BY submitted_at DESC,file_id LIMIT 20
				""").param("id", id).query().listOfRows();
	}

	@Transactional(readOnly = true)
	public ManagedFileService.FileContent document(String id, String file, Authentication actor) {
		task(id, actor, false);
		if (!db.sql("SELECT EXISTS(SELECT 1 FROM edu_admission_checkin_document WHERE candidate_id=:id AND file_id=:file)")
				.param("id", id).param("file", file).query(Boolean.class).single()) {
			throw new AccessDeniedException("补件不属于该报到任务");
		}
		return files.readRestrictedForBusiness(file, FILE_TYPE, id);
	}

	@Transactional
	public void approve(String id, Authentication actor) {
		var task = task(id, actor, true);
		requireStatus(task, "WAITING", "SUBMITTED");
		db.sql("""
				UPDATE edu_admission_checkin SET status='READY',reviewed_by=:actor,updated_at=now(),
				    invite_hash=NULL,invite_until=NULL WHERE candidate_id=:id
				""").param("id", id).param("actor", actor.getName()).update();
		audit.log(actor.getName(), "EDU_ADMISSION_CHECKIN_APPROVE", "candidateId=" + id, task.school());
	}

	public BatchResult complete(String id, String selectedClass, Authentication actor) {
		var tx = new TransactionTemplate(transactions);
		try {
			tx.executeWithoutResult(state -> {
				var task = task(id, actor, true);
				if ("COMPLETE".equals(task.status())) return;
				requireStatus(task, "READY", "FAILED");
				var candidate = admissions.get(id);
				String classId = selectedClass == null || selectedClass.isBlank() ? candidate.getPlannedClassId() : selectedClass;
				admissions.enrollCheckedIn(id, new EnrollmentCommand(required(classId,"报到行政班")));
				db.sql("""
						UPDATE edu_admission_checkin SET status='COMPLETE',completed_at=now(),updated_at=now(),
						    review_note=NULL,attempts=attempts+1 WHERE candidate_id=:id
						""").param("id", id).update();
				audit.log(actor.getName(), "EDU_ADMISSION_CHECKIN_COMPLETE", "candidateId=" + id, task.school());
			});
			return new BatchResult(id,true,"报到建档完成");
		} catch (IllegalArgumentException | IllegalStateException ex) {
			tx.executeWithoutResult(state -> {
				var task = task(id, actor, true);
				if (!List.of("READY","FAILED").contains(task.status())) return;
				db.sql("""
						UPDATE edu_admission_checkin SET status='FAILED',attempts=attempts+1,
						    review_note=left(:reason,1000),updated_at=now() WHERE candidate_id=:id
						""").param("id",id).param("reason",ex.getMessage()).update();
			});
			return new BatchResult(id,false,ex.getMessage());
		}
	}

	public List<BatchResult> retry(String school, String batch, Authentication actor) {
		scopes.requireOrganization(actor, school);
		return db.sql("""
				SELECT task.candidate_id FROM edu_admission_checkin task
				JOIN edu_admission_candidate c ON c.id=task.candidate_id
				WHERE task.organization_id=:school AND c.source_batch_no=:batch AND task.status='FAILED'
				ORDER BY task.updated_at,task.candidate_id LIMIT 100
				""").param("school",school).param("batch",required(batch,"录取批次")).query(String.class).list()
				.stream().map(id -> complete(id,null,actor)).toList();
	}

	private record Task(String id, String school, String status) {}

	private Task task(String id, Authentication actor, boolean lock) {
		var result = db.sql("SELECT candidate_id,organization_id,status FROM edu_admission_checkin WHERE candidate_id=:id"
				+ (lock ? " FOR UPDATE" : "")).param("id",id)
				.query((rs,n) -> new Task(rs.getString(1),rs.getString(2),rs.getString(3))).optional()
				.orElseThrow(() -> new IllegalArgumentException("报到任务不存在"));
		scopes.requireOrganization(actor, result.school());
		return result;
	}

	private void requireStatus(Task task, String... states) {
		if (!List.of(states).contains(task.status())) throw new IllegalStateException("当前报到状态不能执行该操作");
	}

	private String required(String text, String label) {
		if (text == null || text.isBlank()) throw new IllegalArgumentException("请填写" + label);
		return text.strip();
	}

	private String inviteHash(String token) {
		if (token == null || !token.matches("[A-Za-z0-9_-]{43}")) throw new AccessDeniedException("补件链接无效");
		return hash(token);
	}

	private String hash(String token) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII)));
		} catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException(exception);
		}
	}

}
