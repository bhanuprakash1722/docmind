package com.docmind.api;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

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

    private Instant createdAt;

    protected Document() {
    }

    public Document(String title, String body) {
        this.id = UUID.randomUUID();
        this.title = title;
        this.body = body;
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

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void update(String title, String body) {
        this.title = title;
        this.body = body;
    }
}
