package com.chronos.education.supervision.dao;
import com.chronos.education.supervision.model.SupervisionPlan;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
public interface SupervisionPlanRepository extends JpaRepository<SupervisionPlan, String> {
	List<SupervisionPlan> findBySchoolIdOrderByCreateTimeDesc(String schoolId);
	List<SupervisionPlan> findBySchoolIdInOrderByCreateTimeDesc(java.util.Collection<String> schoolIds);

	@org.springframework.data.jpa.repository.Query("""
			select p from SupervisionPlan p where p.schoolId = :school
			and (:status = '' or p.status = :status)
			and (:keyword = '' or locate(lower(:keyword), lower(p.name)) > 0)
			order by p.createTime desc, p.id
			""")
	org.springframework.data.domain.Page<SupervisionPlan> page(String school, String keyword, String status,
			org.springframework.data.domain.Pageable page);
}
