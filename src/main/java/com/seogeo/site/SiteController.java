package com.seogeo.site;

import com.seogeo.auth.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/sites")
public class SiteController {

    private final SiteService siteService;
    private final CurrentUser currentUser;

    public SiteController(SiteService siteService, CurrentUser currentUser) {
        this.siteService = siteService;
        this.currentUser = currentUser;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SiteDtos.SiteResponse create(@Valid @RequestBody SiteDtos.CreateSiteRequest req) {
        return SiteDtos.SiteResponse.from(siteService.create(currentUser.tenantId(), req));
    }

    @GetMapping
    public List<SiteDtos.SiteResponse> list() {
        return siteService.list(currentUser.tenantId()).stream().map(SiteDtos.SiteResponse::from).toList();
    }

    @GetMapping("/{id}")
    public SiteDtos.SiteResponse get(@PathVariable UUID id) {
        return SiteDtos.SiteResponse.from(siteService.get(currentUser.tenantId(), id));
    }

    @PutMapping("/{id}/settings")
    public SiteDtos.SiteResponse updateSettings(@PathVariable UUID id,
                                                @Valid @RequestBody SiteDtos.SettingsRequest req) {
        return SiteDtos.SiteResponse.from(siteService.updateSettings(currentUser.tenantId(), id, req));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        siteService.delete(currentUser.tenantId(), id);
    }
}
