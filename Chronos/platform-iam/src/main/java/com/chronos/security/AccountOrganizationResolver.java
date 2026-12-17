package com.chronos.security;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.chronos.Idao.IAdminUserRepository;
import com.chronos.Idao.IEmployeeAssignmentRepository;
import com.chronos.Idao.IOrganizationRepository;
import com.chronos.model.pojo.AdminUser;
import com.chronos.model.pojo.EmployeeAssignment;
import com.chronos.model.pojo.Organization;

/** Resolves direct business affiliation independently of delegated data permissions. */
@Component
public class AccountOrganizationResolver {
	private final IAdminUserRepository users;
	private final IEmployeeAssignmentRepository assignments;
	private final IOrganizationRepository organizations;

	public AccountOrganizationResolver(IAdminUserRepository users, IEmployeeAssignmentRepository assignments,
			IOrganizationRepository organizations) {
		this.users = users;
		this.assignments = assignments;
		this.organizations = organizations;
	}

	public Set<String> organizationIds(AdminUser user) {
		if (user == null) return Set.of();
		String accountOrganization = user.getOrganizationId();
		if (accountOrganization != null && !accountOrganization.isBlank()) {
			return Set.of(accountOrganization);
		}
		String employeeId = user.getEmployeeId();
		if (employeeId == null || employeeId.isBlank()
				|| "STUDENT".equals(user.getAccountType()) || "PARENT".equals(user.getAccountType())) {
			return Set.of();
		}

		// Legacy employee accounts may only be linked to a current assignment.
		Set<String> ids = assignments.findCurrentAssignments(employeeId, LocalDate.now()).stream()
				.map(EmployeeAssignment::getOrganizationId)
				.filter(id -> id != null && !id.isBlank())
				.collect(Collectors.toSet());
		if (ids.isEmpty()) return Set.of();
		return organizations.findAllById(ids).stream()
				.filter(organization -> Integer.valueOf(1).equals(organization.getStatus()))
				.map(Organization::getId).collect(Collectors.toUnmodifiableSet());
	}

	public String uniqueOrganizationId(String username) {
		return uniqueOrganizationId(users.findByUsername(username));
	}

	public String uniqueOrganizationId(AdminUser user) {
		Set<String> ids = organizationIds(user);
		return ids.size() == 1 ? ids.iterator().next() : null;
	}

	public boolean belongsTo(AdminUser user, Collection<String> candidates) {
		return organizationIds(user).stream().anyMatch(candidates::contains);
	}
}
