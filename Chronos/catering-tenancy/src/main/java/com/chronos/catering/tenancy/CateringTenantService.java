package com.chronos.catering.tenancy;

import com.chronos.Idao.IAdminUserRepository;
import com.chronos.catering.tenancy.CateringTenantAccess.Role;
import com.chronos.service.iService.IAuditLogService;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CateringTenantService {
    public enum UnitType { STORE, WAREHOUSE, CENTRAL_KITCHEN }
    public record Tenant(UUID id, String code, String name, String role) {}
    public record Member(String userId, String username, Role role, boolean enabled) {}
    public record Unit(UUID id, String code, String name, UnitType type) {}
    public record Page<T>(List<T> content, long totalElements, boolean operator) {}

    private final JdbcTemplate jdbc;
    private final IAdminUserRepository users;
    private final CateringTenantAccess access;
    private final IAuditLogService audit;

    public CateringTenantService(JdbcTemplate jdbc, IAdminUserRepository users,
            CateringTenantAccess access, IAuditLogService audit) {
        this.jdbc = jdbc;
        this.users = users;
        this.access = access;
        this.audit = audit;
    }

    public Page<Tenant> tenants(Authentication actor, String keyword, int page, int size) {
        String userId = access.accountId(actor);
        boolean operator = CateringTenantAccess.isOperator(actor);
        String where = """
                FROM catering_tenant t LEFT JOIN catering_tenant_member m ON t.id = m.tenant_id
                    AND m.user_id = ? AND m.enabled
                WHERE (? OR m.user_id IS NOT NULL)
                    AND (strpos(lower(t.name), ?) > 0 OR strpos(lower(t.code), ?) > 0 OR ? = '')
                """;
        String q = query(keyword);
        Long total = jdbc.queryForObject("SELECT count(*) " + where, Long.class, userId, operator, q, q, q);
        var rows = jdbc.query("SELECT t.id, t.code, t.name, m.role " + where + " ORDER BY t.code LIMIT ? OFFSET ?",
                (rs, n) -> new Tenant(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4)),
                userId, operator, q, q, q, limit(size), offset(page, size));
        return new Page<>(rows, total, operator);
    }

    @Transactional
    public void createTenant(Authentication actor, String code, String name, String adminUsername) {
        requireOperator(actor);
        String memberId = activeUserId(adminUsername);
        UUID tenant = UUID.randomUUID();
        int inserted = jdbc.update("INSERT INTO catering_tenant(id, code, name) VALUES (?, ?, ?) ON CONFLICT (code) DO NOTHING",
                tenant, code(code), required(name, 160, "名称"));
        if (inserted == 0) throw new IllegalStateException("集团编码已存在");
        writeMember(tenant, memberId, Role.GROUP_ADMIN, true);
        audit.log(actor.getName(), "CATERING_TENANT_CREATE", tenant.toString());
    }

    public Page<Member> members(UUID tenant, Authentication actor, String keyword, int page, int size) {
        access.requireManager(tenant, actor);
        String where = """
                FROM catering_tenant_member m JOIN t_admin_user u ON u.id = m.user_id
                WHERE m.tenant_id = ? AND (? = '' OR strpos(lower(u.username), ?) > 0)
                """;
        String q = query(keyword);
        var rows = jdbc.query("SELECT m.user_id, u.username, m.role, m.enabled " + where
                        + " ORDER BY u.username LIMIT ? OFFSET ?",
                (rs, n) -> new Member(rs.getString(1), rs.getString(2), Role.valueOf(rs.getString(3)), rs.getBoolean(4)),
                tenant, q, q, limit(size), offset(page, size));
        return new Page<>(rows, jdbc.queryForObject("SELECT count(*) " + where, Long.class, tenant, q, q), false);
    }

    @Transactional
    public void onboard(UUID tenant, Authentication actor, String username, Role role) {
        requireOperator(actor);
        lockTenant(tenant);
        String userId = activeUserId(username);
        if (jdbc.update("""
                INSERT INTO catering_tenant_member(tenant_id, user_id, role) VALUES (?, ?, ?)
                ON CONFLICT DO NOTHING
                """, tenant, userId, role.name()) == 0) throw new IllegalStateException("账号已加入该集团");
        audit.log(actor.getName(), "CATERING_MEMBER_ADD", tenant + "/" + userId);
    }

    @Transactional
    public void updateMember(UUID tenant, String userId, Authentication actor, Role role, boolean enabled) {
        access.requireManager(tenant, actor);
        lockTenant(tenant);
        // Recheck after waiting for concurrent membership changes.
        access.requireManager(tenant, actor);
        var previous = jdbc.queryForList("""
                SELECT role FROM catering_tenant_member WHERE tenant_id = ? AND user_id = ?
                """, String.class, tenant, userId);
        if (previous.isEmpty()) throw new AccessDeniedException("当前集团没有该成员");
        if (!CateringTenantAccess.isOperator(actor)
                && (role == Role.GROUP_ADMIN || Role.GROUP_ADMIN.name().equals(previous.getFirst()))) {
            throw new AccessDeniedException("集团管理员变更由平台管理员处理");
        }
        writeMember(tenant, userId, role, enabled);
        Boolean hasAdmin = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM catering_tenant_member m JOIN t_admin_user u ON u.id = m.user_id
                WHERE m.tenant_id = ? AND m.enabled AND m.role = 'GROUP_ADMIN'
                    AND u.status = 1 AND u.account_locked IS NOT TRUE)
                """, Boolean.class, tenant);
        if (!Boolean.TRUE.equals(hasAdmin)) throw new IllegalStateException("集团必须保留至少一名已启用管理员");
        audit.log(actor.getName(), "CATERING_MEMBER_UPDATE", tenant + "/" + userId);
    }

    public Page<Unit> units(UUID tenant, Authentication actor, String keyword, int page, int size) {
        access.requireMember(tenant, actor);
        String where = """
                FROM catering_operating_unit WHERE tenant_id = ?
                AND (? = '' OR strpos(lower(name), ?) > 0 OR strpos(lower(code), ?) > 0)
                """;
        String q = query(keyword);
        var rows = jdbc.query("SELECT id, code, name, type " + where + " ORDER BY code LIMIT ? OFFSET ?",
                (rs, n) -> new Unit(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                        UnitType.valueOf(rs.getString(4))), tenant, q, q, q, limit(size), offset(page, size));
        return new Page<>(rows, jdbc.queryForObject("SELECT count(*) " + where, Long.class, tenant, q, q, q), false);
    }

    @Transactional
    public void createUnit(UUID tenant, Authentication actor, String code, String name, UnitType type) {
        if (access.requireMember(tenant, actor) != Role.GROUP_ADMIN) throw new AccessDeniedException("需要集团管理员权限");
        lockTenant(tenant);
        if (access.requireMember(tenant, actor) != Role.GROUP_ADMIN) throw new AccessDeniedException("需要集团管理员权限");
        int inserted = jdbc.update("""
                INSERT INTO catering_operating_unit(id, tenant_id, code, name, type) VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (tenant_id, code) DO NOTHING
                """, UUID.randomUUID(), tenant, code(code), required(name, 160, "名称"), type.name());
        if (inserted == 0) throw new IllegalStateException("该集团内经营组织编码已存在");
        audit.log(actor.getName(), "CATERING_UNIT_CREATE", tenant + "/" + code);
    }

    private void lockTenant(UUID tenant) {
        if (jdbc.queryForList("SELECT id FROM catering_tenant WHERE id = ? FOR UPDATE", UUID.class, tenant).isEmpty()) {
            throw new AccessDeniedException("无权访问该餐饮集团");
        }
    }

    private void writeMember(UUID tenant, String userId, Role role, boolean enabled) {
        jdbc.update("""
                INSERT INTO catering_tenant_member(tenant_id, user_id, role, enabled) VALUES (?, ?, ?, ?)
                ON CONFLICT (tenant_id, user_id) DO UPDATE SET role = EXCLUDED.role, enabled = EXCLUDED.enabled
                """, tenant, userId, role.name(), enabled);
    }

    private String activeUserId(String username) {
        var user = users.findByUsername(required(username, 100, "账号"));
        if (user == null || !Integer.valueOf(1).equals(user.getStatus()) || Boolean.TRUE.equals(user.getAccountLocked())) {
            throw new IllegalArgumentException("请选择已启用的平台账号");
        }
        return user.getId();
    }

    private static void requireOperator(Authentication actor) {
        if (!CateringTenantAccess.isOperator(actor)) throw new AccessDeniedException("需要平台管理员权限");
    }

    private static String code(String value) {
        String result = required(value, 48, "编码").toUpperCase(Locale.ROOT);
        if (!result.matches("[A-Z0-9][A-Z0-9_-]*")) throw new IllegalArgumentException("编码仅支持字母、数字、下划线及连字符");
        return result;
    }

    private static String required(String value, int max, String label) {
        if (value == null || value.isBlank() || value.strip().length() > max) {
            throw new IllegalArgumentException(label + "不能为空且最多 " + max + " 字符");
        }
        return value.strip();
    }

    private static String query(String value) {
        return value == null ? "" : value.strip().toLowerCase(Locale.ROOT);
    }

    private static int limit(int size) {
        return Math.clamp(size, 1, 100);
    }

    private static long offset(int page, int size) {
        return (long) Math.max(page, 0) * limit(size);
    }
}
