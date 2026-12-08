package com.seogeo.site;

import com.seogeo.common.ConflictException;
import com.seogeo.common.NotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@Service
public class SiteService {

    private final SiteRepository sites;

    public SiteService(SiteRepository sites) {
        this.sites = sites;
    }

    @Transactional
    public Site create(UUID tenantId, SiteDtos.CreateSiteRequest req) {
        URI root = UrlNormalizer.siteRoot(req.url());
        if (sites.existsByTenantIdAndHost(tenantId, root.getHost())) {
            throw new ConflictException("Site already added: " + root.getHost());
        }
        String name = req.name() == null || req.name().isBlank() ? root.getHost() : req.name().trim();
        return sites.save(new Site(tenantId, root.toString(), root.getHost(), name));
    }

    @Transactional(readOnly = true)
    public List<Site> list(UUID tenantId) {
        return sites.findAllByTenantIdOrderByCreatedAtDesc(tenantId);
    }

    @Transactional(readOnly = true)
    public Site get(UUID tenantId, UUID siteId) {
        return sites.findByIdAndTenantId(siteId, tenantId)
                .orElseThrow(() -> new NotFoundException("Site not found"));
    }

    @Transactional
    public Site updateSettings(UUID tenantId, UUID siteId, SiteDtos.SettingsRequest req) {
        Site site = get(tenantId, siteId);
        site.updateSettings(req.reviewMode(), req.spotCheckPercent(), req.publishStatus());
        return site;
    }

    @Transactional
    public void delete(UUID tenantId, UUID siteId) {
        sites.delete(get(tenantId, siteId));
    }
}
