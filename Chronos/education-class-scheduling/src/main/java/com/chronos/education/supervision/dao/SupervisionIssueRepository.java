package com.chronos.education.supervision.dao;
import com.chronos.education.supervision.model.SupervisionIssue;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
public interface SupervisionIssueRepository extends JpaRepository<SupervisionIssue, String> {
	List<SupervisionIssue> findByStatusAndDueAtBefore(String status, LocalDateTime time);
	List<SupervisionIssue> findBySchoolIdOrderByCreateTimeDesc(String schoolId);
	List<SupervisionIssue> findByOwnerIdOrderByCreateTimeDesc(String ownerId);
	List<SupervisionIssue> findByRecordId(String recordId);

	@org.springframework.data.jpa.repository.Query("""
			select i from SupervisionIssue i, SupervisionRecord r, SupervisionAssignment a
			where i.recordId = r.id and r.assignmentId = a.id and i.schoolId = :school
			and (:term = '' or a.patrolTermCode = :term)
			and (:status = '' or i.status = :status)
			and (:keyword = '' or locate(lower(:keyword), lower(concat(i.title, ' ', coalesce(i.ownerId, ''),
				' ', coalesce(a.patrolDepartmentName, '')))) > 0)
			order by i.createTime desc, i.id
			""")
	org.springframework.data.domain.Page<SupervisionIssue> page(String school, String term, String keyword,
			String status, org.springframework.data.domain.Pageable page);
}
