package com.chronos.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.chronos.Idao.IAdminUserRepository;
import com.chronos.Idao.IEmployeeAssignmentRepository;
import com.chronos.Idao.IOrganizationRepository;
import com.chronos.model.pojo.AdminUser;
import com.chronos.model.pojo.EmployeeAssignment;
import com.chronos.model.pojo.Organization;

class AccountOrganizationResolverTest {
	private final IAdminUserRepository users = mock(IAdminUserRepository.class);
	private final IEmployeeAssignmentRepository assignments = mock(IEmployeeAssignmentRepository.class);
	private final IOrganizationRepository organizations = mock(IOrganizationRepository.class);
	private final AccountOrganizationResolver resolver = new AccountOrganizationResolver(users, assignments, organizations);

	@Test
	void configuredAccountOrganizationDoesNotExpandToOtherAssignments() {
		AdminUser staff = staff();
		staff.setOrganizationId("school-a");

		assertThat(resolver.organizationIds(staff)).containsExactly("school-a");
		assertThat(resolver.belongsTo(staff, Set.of("school-b"))).isFalse();
		verifyNoInteractions(assignments, organizations);
	}

	@Test
	void legacyStaffUsesOnlyDistinctActiveOrganizationsFromCurrentAssignments() {
		AdminUser staff = staff();
		staff.setOrganizationId(" ");
		when(users.findByUsername("staff")).thenReturn(staff);
		when(assignments.findCurrentAssignments(eq("employee"), any()))
				.thenReturn(List.of(assignment("school-a"), assignment("school-a"), assignment("disabled"),
						assignment("missing"), assignment(null)));
		when(organizations.findAllById(Set.of("school-a", "disabled", "missing")))
				.thenReturn(List.of(organization("school-a", 1), organization("disabled", 0)));

		assertThat(resolver.uniqueOrganizationId("staff")).isEqualTo("school-a");
		assertThat(resolver.belongsTo(staff, Set.of("disabled", "missing"))).isFalse();
	}

	@Test
	void multiOrganizationStaffCanBeMatchedInContextAndHasNoImplicitDefault() {
		AdminUser staff = staff();
		when(assignments.findCurrentAssignments(eq("employee"), any()))
				.thenReturn(List.of(assignment("school-a"), assignment("school-b")));
		when(organizations.findAllById(Set.of("school-a", "school-b")))
				.thenReturn(List.of(organization("school-a", 1), organization("school-b", 1)));

		assertThat(resolver.organizationIds(staff)).containsExactlyInAnyOrder("school-a", "school-b");
		assertThat(resolver.belongsTo(staff, Set.of("school-b"))).isTrue();
		assertThat(resolver.uniqueOrganizationId(staff)).isNull();
	}

	@Test
	void studentAndParentUseExplicitSchoolOwnership() {
		for (String accountType : List.of("STUDENT", "PARENT")) {
			AdminUser account = staff();
			account.setAccountType(accountType);

			assertThat(resolver.uniqueOrganizationId(account)).isNull();
			account.setOrganizationId("school-a");
			assertThat(resolver.uniqueOrganizationId(account)).isEqualTo("school-a");
		}
		verifyNoInteractions(assignments, organizations);
	}

	private AdminUser staff() {
		AdminUser account = new AdminUser();
		account.setEmployeeId("employee");
		return account;
	}

	private EmployeeAssignment assignment(String organizationId) {
		EmployeeAssignment assignment = new EmployeeAssignment();
		assignment.setOrganizationId(organizationId);
		return assignment;
	}

	private Organization organization(String id, int status) {
		Organization organization = new Organization();
		organization.setId(id);
		organization.setStatus(status);
		return organization;
	}
}
