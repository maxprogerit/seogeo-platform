package com.seogeo.content;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/** One version of a page as written by the AI or edited by a user. Mirrors schemas/content-draft.json. */
public record ContentDraft(
        @NotBlank @Size(max = 200) String title,
        @NotBlank @Size(max = 400) String metaDescription,
        @NotBlank @Size(max = 200) String slug,
        @NotBlank @Size(max = 300) String h1,
        @NotBlank @Size(max = 100_000) String bodyHtml,
        @NotNull @Size(max = 15) List<@Valid Faq> faq) {

    public record Faq(@NotBlank String question, @NotBlank String answer) {
    }
}
