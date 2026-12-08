package com.seogeo.site;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public final class SiteDtos {

    private SiteDtos() {
    }

    public record CreateSiteRequest(@NotBlank @Size(max = 2048) String url, @Size(max = 200) String name) {
    }

    public record SiteResponse(UUID id, String url, String host, String name, ReviewMode reviewMode,
                               int spotCheckPercent, PublishStatus publishStatus, Instant createdAt) {
        static SiteResponse from(Site s) {
            return new SiteResponse(s.getId(), s.getUrl(), s.getHost(), s.getName(), s.getReviewMode(),
                    s.getSpotCheckPercent(), s.getPublishStatus(), s.getCreatedAt());
        }
    }

    public record SettingsRequest(@NotNull ReviewMode reviewMode,
                                  @Min(0) @Max(100) int spotCheckPercent,
                                  @NotNull PublishStatus publishStatus) {
    }
}
