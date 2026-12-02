package com.chronos.catering.tenancy;

import com.chronos.Idao.IAdminUserRepository;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

@Component
public class CateringTenantAccess {
    public enum Role { GROUP_ADMIN, PROCUREMENT, WAREHOUSE, STORE, VIEWER }

    private final JdbcTemplate jdbc;
    private final IAdminUserRepository users;

    public CateringTenantAccess(JdbcTemplate jdbc, IAdminUserRepository users) {
        this.jdbc = jdbc;
        this.users = users;
    }

    public static boolean isOperator(Authentication actor) {
        return actor != null && actor.isAuthenticated() && actor.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_CODE_SUPER_ADMIN".equals(authority.getAuthority()));
    }

    public String accountId(Authentication actor) {
        var user = actor == null ? null : users.findByUsername(actor.getName());
        if (user == null || !Integer.valueOf(1).equals(user.getStatus()) || Boolean.TRUE.equals(user.getAccountLocked())) {
            throw new AccessDeniedException("餐饮账号不可用");
        }
        return user.getId();
    }

    /** Business operations must call this even when the caller is a platform operator. */
    public Role requireMember(UUID tenantId, Authentication actor) {
        return jdbc.queryForList("""
                SELECT role FROM catering_tenant_member
                WHERE tenant_id = ? AND user_id = ? AND enabled
                """, String.class, tenantId, accountId(actor)).stream().findFirst()
                .map(Role::valueOf).orElseThrow(() -> new AccessDeniedException("无权访问该餐饮集团"));
    }

    void requireManager(UUID tenantId, Authentication actor) {
        if (!isOperator(actor) && requireMember(tenantId, actor) != Role.GROUP_ADMIN) {
            throw new AccessDeniedException("需要集团管理员权限");
        }
    }
}
