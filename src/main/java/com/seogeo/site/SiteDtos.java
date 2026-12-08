package com.seogeo.site;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public final class SiteDtos {

    private SiteDtos() {
    }

    public record CreateSiteRequest(@NotBlank @Size(max = 2048) String url, @Size(max = 200) String name) {
    }

    public record SiteResponse(UUID id, String url, String host, String name, Instant createdAt) {
        static SiteResponse from(Site s) {
            return new SiteResponse(s.getId(), s.getUrl(), s.getHost(), s.getName(), s.getCreatedAt());
        }
    }
}
