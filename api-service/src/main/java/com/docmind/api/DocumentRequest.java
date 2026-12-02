package com.docmind.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

/** {@code tags} is optional; tags are normalized (trimmed, lowercased) on save. */
public record DocumentRequest(
        @NotBlank @Size(max = 200) String title,
        @NotBlank @Size(max = 50_000) String body,
        @Size(max = 20) List<@NotBlank @Size(max = 50) String> tags) {

    public DocumentRequest(String title, String body) {
        this(title, body, null);
    }
}
