package com.chronos.catering.tenancy;

import com.chronos.catering.tenancy.CateringTenantAccess.Role;
import com.chronos.catering.tenancy.CateringTenantService.*;
import com.chronos.commons.model.ResultData;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/catering/tenants")
public class CateringTenantController {
    public record CreateTenant(@NotBlank String code, @NotBlank String name, @NotBlank String adminUsername) {}
    public record AddMember(@NotBlank String username, @NotNull Role role) {}
    public record UpdateMember(@NotNull Role role, @NotNull Boolean enabled) {}
    public record CreateUnit(@NotBlank String code, @NotBlank String name, @NotNull UnitType type) {}

    private final CateringTenantService service;

    public CateringTenantController(CateringTenantService service) {
        this.service = service;
    }

    @GetMapping
    ResultData<Page<Tenant>> tenants(Authentication actor, @RequestParam(defaultValue = "") String keyword,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ok(service.tenants(actor, keyword, page, size));
    }

    @PostMapping
    ResultData<Void> createTenant(Authentication actor, @Valid @RequestBody CreateTenant command) {
        service.createTenant(actor, command.code(), command.name(), command.adminUsername());
        return ok(null);
    }

    @GetMapping("/{tenant}/members")
    ResultData<Page<Member>> members(@PathVariable UUID tenant, Authentication actor,
            @RequestParam(defaultValue = "") String keyword, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ok(service.members(tenant, actor, keyword, page, size));
    }

    @PostMapping("/{tenant}/members")
    ResultData<Void> addMember(@PathVariable UUID tenant, Authentication actor, @Valid @RequestBody AddMember command) {
        service.onboard(tenant, actor, command.username(), command.role());
        return ok(null);
    }

    @PutMapping("/{tenant}/members/{userId}")
    ResultData<Void> updateMember(@PathVariable UUID tenant, @PathVariable String userId, Authentication actor,
            @Valid @RequestBody UpdateMember command) {
        service.updateMember(tenant, userId, actor, command.role(), command.enabled());
        return ok(null);
    }

    @GetMapping("/{tenant}/units")
    ResultData<Page<Unit>> units(@PathVariable UUID tenant, Authentication actor,
            @RequestParam(defaultValue = "") String keyword, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ok(service.units(tenant, actor, keyword, page, size));
    }

    @PostMapping("/{tenant}/units")
    ResultData<Void> addUnit(@PathVariable UUID tenant, Authentication actor, @Valid @RequestBody CreateUnit command) {
        service.createUnit(tenant, actor, command.code(), command.name(), command.type());
        return ok(null);
    }

    private static <T> ResultData<T> ok(T data) {
        return ResultData.<T>builder().code("200").msg("成功").data(data).build();
    }
}
