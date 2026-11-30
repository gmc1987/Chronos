package com.chronos.education.supervision.dao;
import com.chronos.education.supervision.model.SupervisionRecord;
import java.util.Optional;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
public interface SupervisionRecordRepository extends JpaRepository<SupervisionRecord, String> {
	Optional<SupervisionRecord> findByAssignmentId(String assignmentId);
	List<SupervisionRecord> findBySchoolIdOrderBySubmittedAtDesc(String schoolId);

	@org.springframework.data.jpa.repository.Query("""
			select r from SupervisionRecord r, SupervisionAssignment a
			where r.assignmentId = a.id and r.schoolId = :school
			and (:term = '' or a.patrolTermCode = :term)
			and (:keyword = '' or locate(lower(:keyword), lower(concat(r.supervisorId, ' ', r.teacherId, ' ',
				coalesce(a.observedCourse, ''), ' ', coalesce(a.patrolDepartmentName, '')))) > 0)
			order by r.submittedAt desc, r.id
			""")
	org.springframework.data.domain.Page<SupervisionRecord> page(String school, String term, String keyword,
			org.springframework.data.domain.Pageable page);
}
