package com.seogeo.content;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class ContentDtos {

    private ContentDtos() {
    }

    public record CreateRequest(@NotNull ContentType type,
                                @NotBlank @Size(max = 200) String targetKeyword,
                                @Size(max = 10) List<@NotBlank String> secondaryKeywords,
                                @Size(max = 2048) String targetUrl,
                                @Size(max = 4000) String brief) {
    }

    public record NoteRequest(@Size(max = 4000) String note) {
    }

    public record RevisionRequest(@NotBlank @Size(max = 4000) String instructions) {
    }

    public record VersionResponse(int version, String source, int qualityScore, boolean hardChecksPassed,
                                  ContentDraft draft, QualityReport quality, String model, String promptVersion,
                                  int llmCalls, Instant createdAt) {
    }

    public record VersionSummary(int version, String source, int qualityScore, boolean hardChecksPassed,
                                 String model, int llmCalls, Instant createdAt) {
    }

    public record ContentResponse(UUID id, UUID siteId, ContentType type, String targetKeyword,
                                  List<String> secondaryKeywords, String targetUrl, ContentStatus status,
                                  String reviewNote, String publishedUrl, Long remotePostId, Instant publishedAt,
                                  String error, Instant createdAt, Instant updatedAt, VersionResponse current) {
    }
}
