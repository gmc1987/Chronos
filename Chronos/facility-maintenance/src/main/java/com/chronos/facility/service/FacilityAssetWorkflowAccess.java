package com.chronos.facility.service;

import com.chronos.security.AdminUserDetailsService;
import com.chronos.security.DirectoryDataScopeGuard;
import com.chronos.security.IamAuthorization;
import com.chronos.workflow.WorkflowTaskAccessGuard;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Component;

@Component
public class FacilityAssetWorkflowAccess implements WorkflowTaskAccessGuard {
	public static final String PREFIX = "FACILITY_ASSET_";
	private final JdbcTemplate jdbc;
	private final AdminUserDetailsService accounts;
	private final DirectoryDataScopeGuard scope;
	private final IamAuthorization permissions;

	public FacilityAssetWorkflowAccess(JdbcTemplate jdbc, AdminUserDetailsService accounts, DirectoryDataScopeGuard scope,
			IamAuthorization permissions) {
		this.jdbc = jdbc;
		this.accounts = accounts;
		this.scope = scope;
		this.permissions = permissions;
	}

	@Override
	public boolean supports(String flowCode) {
		return flowCode != null && flowCode.startsWith(PREFIX);
	}

	@Override
	public boolean canAccess(String requestId, String actor) {
		return access(requestId, actor, false);
	}

	private boolean access(String requestId, String actor, boolean historyOnly) {
		var requests = jdbc.queryForList("""
				SELECT organization_id,destination_id,requested_by,operation,status FROM fm_asset_lifecycle_request WHERE id=?
				""", requestId);
		if (requests.isEmpty()) return false;
		var request = requests.getFirst();
		if (!historyOnly && "DESIGN".equals(request.get("operation"))
				&& List.of("FIRST_REVIEW", "SECOND_REVIEW").contains(request.get("status"))) return false;
		return actor.equals(request.get("requested_by"))
				? canStart(request, actor) : canReview(request, actor);
	}

	@Override
	public boolean canView(String businessKey, String actor) {
		return access(businessKey, actor, true);
	}

	@Override
	public void requireAccess(String businessKey, String actor) {
		if (!canAccess(businessKey, actor)) throw new AccessDeniedException("无权处理该机构的资产申请");
	}

	boolean canStart(Map<String, Object> request, String actor) {
		var identity = identity(actor);
		return identity != null && permissions.has(identity, "facility:asset:manage") && withinScope(request, actor);
	}

	boolean canReview(Map<String, Object> request, String actor) {
		if (actor.equals(request.get("requested_by"))) return false;
		var identity = identity(actor);
		return identity != null && permissions.has(identity, "facility:asset-lifecycle:review")
				&& permissions.has(identity, "workflow:instance:view")
				&& permissions.has(identity, "workflow:task:approve")
				&& permissions.has(identity, "workflow:task:reject")
				&& permissions.has(identity, "workflow:task:claim")
				&& withinScope(request, actor);
	}

	List<String> candidates(Map<String, Object> request, List<String> excluded) {
		var names = jdbc.queryForList("""
				SELECT DISTINCT u.username FROM t_admin_user u
				JOIN t_user_role ur ON ur.user_id=u.id JOIN t_role r ON r.id=ur.role_id AND r.status=1
				JOIN (
				    SELECT role_id,permission_id FROM t_role_permission
				    UNION SELECT role_id,permission_id FROM t_role_menu_permission
				) rp ON rp.role_id=r.id
				JOIN t_permission p ON p.id=rp.permission_id AND p.status=1
				WHERE u.status=1 AND p.permission_code='facility:asset-lifecycle:review'
				ORDER BY u.username
				""", String.class);
		return names.stream().filter(name -> !excluded.contains(name) && canReview(request, name)).toList();
	}

	private boolean withinScope(Map<String, Object> request, String actor) {
		var allowed = scope.visibleOrganizationIds(actor);
		return allowed == null || (allowed.contains(request.get("organization_id"))
				&& (request.get("destination_id") == null || allowed.contains(request.get("destination_id"))));
	}

	private Authentication identity(String actor) {
		try {
			var account = accounts.loadUserByUsername(actor);
			return account.isEnabled() && account.isAccountNonLocked()
					? UsernamePasswordAuthenticationToken.authenticated(actor, null, account.getAuthorities()) : null;
		} catch (UsernameNotFoundException ignored) {
			return null;
		}
	}
}
