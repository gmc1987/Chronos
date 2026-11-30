package com.chronos.education.scheduling.dao;

import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import com.chronos.education.scheduling.model.AdmissionCandidate;

public interface AdmissionCandidateRepository extends JpaRepository<AdmissionCandidate, String> {
	Optional<AdmissionCandidate> findByAdmissionYearAndCandidateNo(Integer admissionYear, String candidateNo);

	@org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
	@Query("select candidate from AdmissionCandidate candidate where candidate.id = :id")
	Optional<AdmissionCandidate> lockForEnrollment(String id);

	@Query(value = "select exists(select 1 from edu_admission_checkin where candidate_id = :id)", nativeQuery = true)
	boolean hasCheckinTask(String id);

	@Query("""
		select value from AdmissionCandidate value
		where (:status = '' or value.admissionStatus = :status)
		  and (:keyword = '' or lower(value.studentName) like concat('%', :keyword, '%')
		       or lower(value.candidateNo) like concat('%', :keyword, '%')
		       or lower(coalesce(value.admissionNo, '')) like concat('%', :keyword, '%'))
		order by value.admissionYear desc, value.createTime desc
		""")
	Page<AdmissionCandidate> search(@Param("status") String status, @Param("keyword") String keyword, Pageable pageable);

	@Query("""
		select value from AdmissionCandidate value
		where value.organizationId in :organizationIds
		  and (:status = '' or value.admissionStatus = :status)
		  and (:keyword = '' or lower(value.studentName) like concat('%', :keyword, '%')
		       or lower(value.candidateNo) like concat('%', :keyword, '%')
		       or lower(coalesce(value.admissionNo, '')) like concat('%', :keyword, '%'))
		order by value.admissionYear desc, value.createTime desc
		""")
	Page<AdmissionCandidate> searchInOrganizations(@Param("organizationIds") java.util.Collection<String> organizationIds,
			@Param("status") String status, @Param("keyword") String keyword, Pageable pageable);
}
