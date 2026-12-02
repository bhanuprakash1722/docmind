package com.docmind.api;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Collectors;

@Entity
@Table(name = "documents")
public class Document {

    @Id
    private UUID id;

    @Column(nullable = false, length = 200)
    private String title;

    /** Bodies run up to 50,000 chars (see DocumentRequest), far past varchar(255). */
    @Column(nullable = false, columnDefinition = "TEXT")
    private String body;

    /**
     * User-assigned labels, one row per tag in document_tags. Normalized (trimmed,
     * lowercased, de-duplicated) so search filters match predictably.
     */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "document_tags", joinColumns = @JoinColumn(name = "document_id"))
    @Column(name = "tag", nullable = false, length = 50)
    private List<String> tags = new ArrayList<>();

    private Instant createdAt;

    protected Document() {
    }

    public Document(String title, String body) {
        this(title, body, List.of());
    }

    public Document(String title, String body, List<String> tags) {
        this.id = UUID.randomUUID();
        this.title = title;
        this.body = body;
        this.tags = normalizeTags(tags);
        this.createdAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public String getBody() {
        return body;
    }

    public List<String> getTags() {
        return tags;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void update(String title, String body, List<String> tags) {
        this.title = title;
        this.body = body;
        this.tags = normalizeTags(tags);
    }

    /** Trims, lowercases, drops blanks and duplicates, preserving first-seen order. */
    static List<String> normalizeTags(List<String> tags) {
        if (tags == null) {
            return new ArrayList<>();
        }
        return tags.stream()
                .map(tag -> tag.trim().toLowerCase(Locale.ROOT))
                .filter(tag -> !tag.isEmpty())
                .distinct()
                .collect(Collectors.toCollection(ArrayList::new));
    }
}
