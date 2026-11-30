package com.chronos.education.scheduling.dao;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import com.chronos.education.scheduling.model.TeacherAcademicProfile;

public interface TeacherAcademicProfileRepository extends JpaRepository<TeacherAcademicProfile, String> {
	Optional<TeacherAcademicProfile> findByTeacherNo(String teacherNo);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<TeacherAcademicProfile> findLockedById(String id);
	List<TeacherAcademicProfile> findAllByOrderByTeacherNo();
	Page<TeacherAcademicProfile> findAllByOrderByTeacherNo(Pageable pageable);
	List<TeacherAcademicProfile> findByIdInOrderByTeacherNo(List<String> ids);
	Page<TeacherAcademicProfile> findByIdInOrderByTeacherNo(
			List<String> ids,
			Pageable pageable);
	Optional<TeacherAcademicProfile> findByEmployeeId(String employeeId);
	@Query("""
			select profile from TeacherAcademicProfile profile
			where profile.id in :ids or profile.employeeId in :ids
			""")
	List<TeacherAcademicProfile> findByIdInOrEmployeeIdIn(@Param("ids") List<String> ids);
	List<TeacherAcademicProfile> findByDepartmentIdAndEnabledTrueOrderByTeacherNo(String departmentId);

	@Query("""
			select t from TeacherAcademicProfile t
			where t.enabled = true and (
			    (t.employeeId is null and t.departmentId in :organizations) or exists (
			        select a.id from EmployeeAssignment a where a.employeeId = t.employeeId
			        and a.organizationId in :organizations and a.status = 1
			        and (a.effectiveFrom is null or a.effectiveFrom <= :date)
			        and (a.effectiveTo is null or a.effectiveTo >= :date)
			    )
			) order by t.teacherNo
			""")
	List<TeacherAcademicProfile> findSupervisionTeachers(java.util.Set<String> organizations, java.time.LocalDate date);
}
