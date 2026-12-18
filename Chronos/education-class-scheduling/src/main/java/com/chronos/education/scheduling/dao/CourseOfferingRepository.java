package com.chronos.education.scheduling.dao;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

import com.chronos.education.scheduling.model.CourseOffering;

public interface CourseOfferingRepository extends JpaRepository<CourseOffering, String> {
	@Query("""
			select count(c) from CourseOffering c where c.teacherId = :teacherId or c.coTeacherId = :teacherId
			""")
	long countTeachingOfferings(@Param("teacherId") String teacherId);

	@Query("select source.administrativeClassId from CombinedOfferingSourceClass source where source.offeringId = :offeringId")
	List<String> findCombinedSourceClassIds(@Param("offeringId") String offeringId);

	Optional<CourseOffering> findBySemesterCodeAndOfferingCode(String semesterCode, String offeringCode);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select offering from CourseOffering offering where offering.id = :id")
	Optional<CourseOffering> findForCombinedUpdate(@Param("id") String id);

	@Query("select co from CourseOffering co where co.semesterCode = :semesterCode and co.status not in ('GRADE_ONLY', 'TEACHING_RESOURCE_ONLY', 'HOMEWORK_ONLY', 'ENROLLMENT_ONLY') order by co.offeringCode")
	List<CourseOffering> findByCampusIdInOrderBySemesterCodeDescOfferingCodeAsc(java.util.Collection<String> campusIds);

	List<CourseOffering> findBySemesterCodeOrderByOfferingCode(String semesterCode);
	List<CourseOffering> findBySemesterCodeAndStatusInOrderByOfferingCode(String semesterCode, java.util.Set<String> statuses);

	@Query("""
			select offering from CourseOffering offering
			where offering.teacherId = :teacherId or offering.coTeacherId = :teacherId
			order by offering.offeringCode
			""")
	List<CourseOffering> findTeachingOfferingsOrderByOfferingCode(@Param("teacherId") String teacherId);
	List<CourseOffering> findByAdministrativeClassIdAndTeacherOptionalTrueAndStatus(
			String administrativeClassId, String status);
	List<CourseOffering> findByAdministrativeClassIdAndSemesterCodeAndStatus(
			String administrativeClassId, String semesterCode, String status);
	@Query("select co from CourseOffering co where co.semesterCode = :semesterCode and co.status not in ('GRADE_ONLY', 'TEACHING_RESOURCE_ONLY', 'HOMEWORK_ONLY', 'ENROLLMENT_ONLY') order by co.offeringCode")
	Page<CourseOffering> findBySemesterCodeOrderByOfferingCode(String semesterCode, Pageable pageable);
	boolean existsByTeacherIdAndCampusIdIn(String teacherId, List<String> campusIds);
	@Query("select distinct offering.teacherId from CourseOffering offering where offering.campusId in :campusIds and offering.teacherId is not null")
	List<String> findDistinctTeacherIdsByCampusIdIn(@Param("campusIds") List<String> campusIds);
	boolean existsBySemesterCodeAndOfferingCode(String semesterCode, String offeringCode);
	List<CourseOffering> findByCourseCode(String courseCode);
}
