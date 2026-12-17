package com.chronos.service.impl;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.security.SecureRandom;

import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.chronos.Idao.IAdminUserRepository;
import com.chronos.Idao.IRoleRepository;
import com.chronos.Idao.IEmployeeRepository;
import com.chronos.commons.utils.BeanCopyUtil;
import com.chronos.model.dto.AdminUserDTO;
import com.chronos.model.dto.TeacherAccountProvisioning;
import com.chronos.model.pojo.AdminUser;
import com.chronos.model.pojo.EmployeeAssignment;
import com.chronos.model.pojo.Organization;
import com.chronos.model.pojo.Role;
import com.chronos.model.vo.AdminUserVO;
import com.chronos.model.vo.RoleVO;
import com.chronos.service.iService.IAdminUserService;
import com.chronos.service.iService.ITeacherAccountProvisioningService;
import com.chronos.service.iService.IRefreshTokenService;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;

@Service("adminUserService")
public class AdminUserServiceImpl implements IAdminUserService, ITeacherAccountProvisioningService {
	@Autowired
	private IAdminUserRepository adminUserRepository;
	@Autowired
	private IRoleRepository roleRepository;
	@Autowired
	private IEmployeeRepository employeeRepository;
	@Autowired
	private PasswordEncoder passwordEncoder;
	@Autowired private IRefreshTokenService refreshTokenService;
	@Autowired private UserRoleAssignmentService roleAssignments;

	public Page<AdminUserVO> pageUsers(AdminUserDTO dto, Pageable pageable) {
		return pageUsers(dto, pageable, null);
	}

	public Page<AdminUserVO> pageUsers(AdminUserDTO dto, Pageable pageable, Set<String> allowedOrganizationIds) {
		AdminUserDTO criteria = dto == null ? new AdminUserDTO() : dto;
		String username = trimToNull(criteria.getUsername());
		String email = trimToNull(criteria.getEmail());
		String organizationId = trimToNull(criteria.getOrganizationId());
		LocalDate today = LocalDate.now();

		Specification<AdminUser> specification = (root, query, builder) -> {
			var predicates = new java.util.ArrayList<jakarta.persistence.criteria.Predicate>();
			if (organizationId != null) {
				if (allowedOrganizationIds != null && !allowedOrganizationIds.contains(organizationId))
					return builder.disjunction();
				predicates.add(accountInOrganizations(root, query, builder, Set.of(organizationId), today));
			} else if (allowedOrganizationIds != null) {
				if (allowedOrganizationIds.isEmpty()) return builder.disjunction();
				predicates.add(accountInOrganizations(root, query, builder, allowedOrganizationIds, today));
			}
			if (username != null && email != null && username.equalsIgnoreCase(email)) {
				// 管理端只有一个“用户名/邮箱”搜索框，会把相同关键词同时传入两个字段。
				// 这里必须按 OR 查询，否则没有邮箱的教职工账号永远无法被检索到。
				String pattern = "%" + username.toLowerCase(java.util.Locale.ROOT) + "%";
				predicates.add(builder.or(
						builder.like(builder.lower(root.get("username")), pattern),
						builder.like(builder.lower(builder.coalesce(root.get("email"), "")), pattern)));
			} else {
				if (username != null) {
					predicates.add(builder.like(
							builder.lower(root.get("username")),
							"%" + username.toLowerCase(java.util.Locale.ROOT) + "%"));
				}
				if (email != null) {
					predicates.add(builder.like(
							builder.lower(builder.coalesce(root.get("email"), "")),
							"%" + email.toLowerCase(java.util.Locale.ROOT) + "%"));
				}
			}
			if (criteria.getStatus() != null) {
				predicates.add(builder.equal(root.get("status"), criteria.getStatus()));
			}
			if (trimToNull(criteria.getEmployeeId()) != null) {
				predicates.add(builder.equal(root.get("employeeId"), criteria.getEmployeeId().trim()));
			}
			if (trimToNull(criteria.getAccountType()) != null) {
				predicates.add(builder.equal(root.get("accountType"), criteria.getAccountType().trim()));
			}
			return builder.and(predicates.toArray(jakarta.persistence.criteria.Predicate[]::new));
		};
		return this.adminUserRepository.findAll(specification, pageable).map(this::toUserSummary);
	}

	private Predicate accountInOrganizations(Root<AdminUser> user, CriteriaQuery<?> query,
			CriteriaBuilder builder, Collection<String> ids, LocalDate today) {
		var assignmentQuery = query.subquery(Integer.class);
		var assignment = assignmentQuery.from(EmployeeAssignment.class);
		var organization = assignmentQuery.from(Organization.class);
		assignmentQuery.select(builder.literal(1)).where(
				builder.equal(assignment.get("employeeId"), user.get("employeeId")),
				builder.equal(assignment.get("status"), 1),
				builder.or(builder.isNull(assignment.get("effectiveFrom")),
						builder.lessThanOrEqualTo(assignment.<LocalDate>get("effectiveFrom"), today)),
				builder.or(builder.isNull(assignment.get("effectiveTo")),
						builder.greaterThanOrEqualTo(assignment.<LocalDate>get("effectiveTo"), today)),
				builder.equal(organization.get("id"), assignment.get("organizationId")),
				builder.equal(organization.get("status"), 1),
				organization.get("id").in(ids));
		return builder.or(user.get("organizationId").in(ids), builder.and(
				builder.equal(builder.trim(builder.coalesce(user.<String>get("organizationId"), "")), ""),
				builder.not(builder.coalesce(user.<String>get("accountType"), "STAFF").in(List.of("STUDENT", "PARENT"))),
				builder.exists(assignmentQuery)));
	}

	private String trimToNull(String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		return value.trim();
	}

	private AdminUserVO toUserSummary(AdminUser user) {
		AdminUserVO vo = AdminUserVO.builder().build();
		BeanUtils.copyProperties(user, vo, "roles");
		return vo;
	}

	@Transactional(readOnly = true)
	public AdminUserVO getUserById(String id) {
		return adminUserRepository.findById(id).map(this::toUserDetail).orElse(null);
	}

	private AdminUserVO toUserDetail(AdminUser user) {
		AdminUserVO vo = toUserSummary(user);

		if (user.getRoles() != null) {
			Set<RoleVO> roleVos = new HashSet<>();
			for (Role r : user.getRoles()) {
				RoleVO rvo = RoleVO.builder().id(r.getId()).roleName(r.getRoleName()).roleCode(r.getRoleCode())
						.status(r.getStatus()).builtIn(r.getBuiltIn()).description(r.getDescription()).build();
				roleVos.add(rvo);
			}

			vo.setRoles(roleVos);
		}
		vo.setManualRoleIds(roleAssignments.manualRoleIds(user.getId()));

		return vo;
	}

	@Transactional(readOnly = true)
	public AdminUserVO getUserByEmployeeId(String employeeId) {
		Optional<AdminUser> user = adminUserRepository.findByEmployeeId(employeeId);
		if (user.isEmpty()) {
			user = employeeRepository.findByEmployeeCode(employeeId)
					.flatMap(employee -> adminUserRepository.findByEmployeeId(employee.getId()));
		}
		return user.map(this::toUserDetail).orElse(null);
	}

	@Transactional
	public void save(AdminUserDTO dto) {
		if (dto == null || dto.getUsername() == null || dto.getUsername().isBlank()) throw new IllegalArgumentException("username required");
		if (dto.getPassword() == null || dto.getPassword().isBlank()) throw new IllegalArgumentException("password required");
		ensureUsernameAvailable(dto.getUsername(), null);
		validateEmployeeBinding(dto.getEmployeeId(), null);
		validatePassword(dto.getPassword());
		AdminUser user = new AdminUser();
		BeanCopyUtil.copyForCreate(dto, user);
		if (user.getCreateTime() == null) {
			user.setCreateTime(LocalDateTime.now());
		}

		if (dto.getPassword() != null && !dto.getPassword().isEmpty()) {
			user.setPassword(this.passwordEncoder.encode(dto.getPassword()));
			user.setPasswordChangedAt(LocalDateTime.now());
		}
		if (user.getAccountType() == null) user.setAccountType("STAFF");
		if (user.getAccountLocked() == null) user.setAccountLocked(false);
		if (user.getFailedLoginAttempts() == null) user.setFailedLoginAttempts(0);
		if (user.getMustChangePassword() == null) user.setMustChangePassword(false);

		this.adminUserRepository.save(user);
		roleAssignments.replaceManualRoles(user, dto.getRoleIds());
		roleAssignments.ensureBaseAccountRole(user);
	}

	@Override
	@Transactional
	public TeacherAccountProvisioning provision(String employeeId, String displayName) {
		if (employeeId == null || employeeId.isBlank()) throw new IllegalArgumentException("employeeId required");
		var employee = employeeRepository.findById(employeeId)
				.orElseGet(() -> employeeRepository.findByEmployeeCode(employeeId)
						.orElseThrow(() -> new IllegalArgumentException("IAM employee not found: " + employeeId)));
		String stableEmployeeId = employee.getId();
		AdminUser existing = adminUserRepository.findByEmployeeId(stableEmployeeId).orElse(null);
		if (existing == null && !stableEmployeeId.equals(employeeId)) existing = adminUserRepository.findByEmployeeId(employeeId).orElse(null);
		Role teacherRole = roleRepository.findByRoleCode("TEACHER");
		if (teacherRole == null) teacherRole = roleRepository.findByRoleCode("EDU_TEACHER");
		if (existing != null) {
			roleAssignments.ensureBaseAccountRole(existing);
			roleAssignments.ensureManualRole(existing, teacherRole, "TEACHER_PROVISIONING");
			return new TeacherAccountProvisioning(existing.getUsername(), stableEmployeeId, false);
		}
		String username = employee.getEmployeeCode();
		ensureUsernameAvailable(username, null);
		AdminUser user = new AdminUser();
		user.setUsername(username); user.setEmployeeId(stableEmployeeId);
		user.setDisplayName(displayName == null || displayName.isBlank() ? employee.getEmployeeName() : displayName);
		user.setAccountType("STAFF"); user.setAccountLocked(false); user.setFailedLoginAttempts(0);
		user.setMustChangePassword(true); user.setStatus(1); user.setCreateTime(LocalDateTime.now());
		user.setPassword(passwordEncoder.encode(generateTemporaryPassword()));
		Role baseRole = roleRepository.findByRoleCode(UserRoleAssignmentService.BASE_ROLE_CODE);
		if (baseRole == null || !Integer.valueOf(1).equals(baseRole.getStatus())) {
			throw new IllegalStateException("基础角色 ROLE_PLATFORM_USER 不存在或未启用");
		}

		user.setRoles(new HashSet<>(Set.of(baseRole)));
		adminUserRepository.save(user);
		roleAssignments.ensureBaseAccountRole(user);
		roleAssignments.ensureManualRole(user, teacherRole, "TEACHER_PROVISIONING");
		return new TeacherAccountProvisioning(username, stableEmployeeId, true);
	}

	@Override
	@Transactional(readOnly = true)
	public TeacherAccountProvisioning find(String employeeId) {
		if (employeeId == null || employeeId.isBlank()) return null;
		return employeeRepository.findById(employeeId).or(() -> employeeRepository.findByEmployeeCode(employeeId))
				.flatMap(employee -> adminUserRepository.findByEmployeeId(employee.getId())
						.map(user -> new TeacherAccountProvisioning(user.getUsername(), employee.getId(), false)))
				.orElse(null);
	}

	private String generateTemporaryPassword() {
		char[] upper = "ABCDEFGHJKLMNPQRSTUVWXYZ".toCharArray();
		char[] lower = "abcdefghijkmnopqrstuvwxyz".toCharArray();
		char[] digits = "23456789".toCharArray();
		SecureRandom random = new SecureRandom();
		StringBuilder value = new StringBuilder(12);
		value.append(upper[random.nextInt(upper.length)]).append(lower[random.nextInt(lower.length)])
				.append(digits[random.nextInt(digits.length)]);
		String all = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";
		while (value.length() < 12) value.append(all.charAt(random.nextInt(all.length())));
		return value.toString();
	}

	@Transactional
	public void update(AdminUserDTO dto) {
		if (dto == null || dto.getId() == null)
			throw new IllegalArgumentException("id required");
		Optional<AdminUser> opt = this.adminUserRepository.findById(dto.getId());
		if (!opt.isPresent())
			throw new IllegalArgumentException("user not found");
		AdminUser user = opt.get();
		ensureUsernameAvailable(dto.getUsername(), user.getId());
		validateEmployeeBinding(dto.getEmployeeId(), user.getId());
		if (dto.getUsername() != null)
			user.setUsername(dto.getUsername());
		if (dto.getEmail() != null)
			user.setEmail(dto.getEmail());
		if (dto.getDisplayName() != null)
			user.setDisplayName(dto.getDisplayName());
		if (dto.getPhone() != null)
			user.setPhone(dto.getPhone());
		if (dto.getAvatarUrl() != null)
			user.setAvatarUrl(dto.getAvatarUrl());
		if (dto.getOrganizationId() != null)
			user.setOrganizationId(dto.getOrganizationId());
		if (dto.getPositionName() != null)
			user.setPositionName(dto.getPositionName());
		if (dto.getEmployeeId() != null)
			user.setEmployeeId(dto.getEmployeeId());
		if (dto.getAccountType() != null)
			user.setAccountType(dto.getAccountType());
		if (dto.getAccountLocked() != null)
			user.setAccountLocked(dto.getAccountLocked());
		if (dto.getMustChangePassword() != null)
			user.setMustChangePassword(dto.getMustChangePassword());
		if (dto.getStatus() != null) {
			boolean disabling = dto.getStatus() == 0 && !Integer.valueOf(0).equals(user.getStatus());
			user.setStatus(dto.getStatus());
			if (disabling) {
				user.setTokenVersion((user.getTokenVersion() == null ? 0 : user.getTokenVersion()) + 1);
				refreshTokenService.revokeAll(user.getUsername());
			}
		}
		if (dto.getPassword() != null && !dto.getPassword().isEmpty()) {
			validatePassword(dto.getPassword());
			user.setPassword(this.passwordEncoder.encode(dto.getPassword()));
			user.setPasswordChangedAt(LocalDateTime.now());
			user.setMustChangePassword(false);
		}
		user.setLastUpdateTime(LocalDateTime.now());
		if (dto.getRoleIds() != null) {
			roleAssignments.replaceManualRoles(user, dto.getRoleIds());
			user.setTokenVersion((user.getTokenVersion() == null ? 0 : user.getTokenVersion()) + 1);
			refreshTokenService.revokeAll(user.getUsername());
		}
		this.adminUserRepository.save(user);
	}

	@Transactional
	public void delete(String id) {
		AdminUser user = this.adminUserRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("user not found"));
		user.setStatus(0); user.setAccountLocked(true); this.adminUserRepository.save(user);
		user.setTokenVersion((user.getTokenVersion() == null ? 0 : user.getTokenVersion()) + 1); this.adminUserRepository.save(user);
		this.refreshTokenService.revokeAll(user.getUsername());
	}

	private void ensureUsernameAvailable(String username, String currentId) {
		if (username == null || username.isBlank()) return;
		AdminUser existing = adminUserRepository.findByUsername(username.trim());
		if (existing != null && !existing.getId().equals(currentId)) throw new IllegalArgumentException("username already exists");
	}

	private void validateEmployeeBinding(String employeeId, String currentUserId) {
		if (employeeId == null || employeeId.isBlank()) return;
		employeeRepository.findById(employeeId).orElseThrow(() -> new IllegalArgumentException("employee not found"));
		adminUserRepository.findByEmployeeId(employeeId).filter(u -> !u.getId().equals(currentUserId))
				.ifPresent(u -> { throw new IllegalArgumentException("employee already has a login account"); });
	}

	private void validatePassword(String password) {
		if (password == null || password.length() < 10 || !password.matches(".*[A-Z].*")
				|| !password.matches(".*[a-z].*") || !password.matches(".*\\d.*")) {
			throw new IllegalArgumentException("password must be at least 10 characters and contain upper-case, lower-case and digit");
		}
	}

}
