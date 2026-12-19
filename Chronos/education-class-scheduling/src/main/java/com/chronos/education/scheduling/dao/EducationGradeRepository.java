package com.chronos.education.scheduling.dao;

import java.util.List;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import com.chronos.education.scheduling.model.EducationGrade;

public interface EducationGradeRepository extends JpaRepository<EducationGrade, String> {
	List<EducationGrade> findAllByOrderByEnrollmentYearDescSortOrderAsc();
	Page<EducationGrade> findAllByOrderByEnrollmentYearDescSortOrderAsc(Pageable pageable);
	List<EducationGrade> findByOrganizationIdInOrderByEnrollmentYearDescSortOrderAsc(Set<String> organizations);
	boolean existsByOrganizationIdAndGradeCode(String organizationId, String gradeCode);
	boolean existsByOrganizationIdAndGradeCodeAndIdNot(String organizationId, String gradeCode, String id);

	@Query("""
			select grade from EducationGrade grade
			where grade.organizationId = :organizationId
				and (lower(grade.gradeCode) like :pattern escape '!'
					or lower(grade.gradeName) like :pattern escape '!'
					or cast(grade.enrollmentYear as string) like :pattern escape '!'
					or lower(grade.educationStage) like :pattern escape '!')
			order by grade.enrollmentYear desc, grade.sortOrder, grade.gradeCode, grade.id
			""")
	Page<EducationGrade> searchByOrganization(String organizationId, String pattern, Pageable pageable);
}
