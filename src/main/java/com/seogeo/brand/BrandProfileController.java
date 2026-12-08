package com.seogeo.brand;

import com.seogeo.auth.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
public class BrandProfileController {

    private final BrandProfileService service;
    private final CurrentUser currentUser;

    public BrandProfileController(BrandProfileService service, CurrentUser currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    public record BrandProfileResponse(UUID id, UUID siteId, int version, BrandProfile.Status status,
                                       BrandProfile.Source source, BrandProfileData profile,
                                       List<String> warnings, String model, String promptVersion,
                                       String error, Instant createdAt) {
    }

    private BrandProfileResponse toResponse(BrandProfile p, boolean withProfile) {
        return new BrandProfileResponse(p.getId(), p.getSiteId(), p.getVersion(), p.getStatus(), p.getSource(),
                withProfile ? service.parse(p) : null, p.getWarnings(), p.getModel(), p.getPromptVersion(),
                p.getError(), p.getCreatedAt());
    }

    @PostMapping("/api/sites/{siteId}/brand-profile")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public BrandProfileResponse generate(@PathVariable UUID siteId) {
        return toResponse(service.generate(currentUser.tenantId(), siteId), false);
    }

    @GetMapping("/api/sites/{siteId}/brand-profile")
    public BrandProfileResponse current(@PathVariable UUID siteId) {
        return toResponse(service.current(currentUser.tenantId(), siteId), true);
    }

    @PutMapping("/api/sites/{siteId}/brand-profile")
    public BrandProfileResponse edit(@PathVariable UUID siteId, @Valid @RequestBody BrandProfileData data) {
        return toResponse(service.saveUserEdit(currentUser.tenantId(), siteId, data), true);
    }

    @GetMapping("/api/sites/{siteId}/brand-profile/versions")
    public List<BrandProfileResponse> versions(@PathVariable UUID siteId) {
        return service.versions(currentUser.tenantId(), siteId).stream().map(p -> toResponse(p, false)).toList();
    }

    @GetMapping("/api/brand-profiles/{id}")
    public BrandProfileResponse get(@PathVariable UUID id) {
        return toResponse(service.get(currentUser.tenantId(), id), true);
    }
}
